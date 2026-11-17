# shi-saas 数据库与 Flyway 迭代方案

> 状态:**定稿 v1.0 · 1.0.0 脚本已在 MySQL 8.0.41 上验证**(8.4 与 `ALGORITHM=INSTANT` 示例脚本待验证) · 日期:2026-10-18
> 配套文档:[01-架构设计](01-architecture.md)
> 目标库:MySQL 8.4(InnoDB,`utf8mb4` / `utf8mb4_0900_ai_ci`)

## 1. 总则

1. **所有结构与基础数据变更都通过 Flyway 迁移脚本完成**,禁止手工改库。
2. **已发布的脚本永不修改**(Flyway 校验和会检测)。要改,就写新版本脚本。
3. **只做前进式迁移**,不写 undo。回滚靠「新的前进脚本 + 发布前备份」。
4. **脚本与发布版本绑定**:能从文件名看出它属于哪个产品版本。
5. **不设物理外键**,完整性由应用与测试保证(原因:大表变更、拆分归档与迁移更灵活,租户拦截器也更易统一)。
6. **凭证不进 SQL**:种子数据里没有任何默认密码,管理员由应用首次启动创建。

## 2. 表与字段规范

### 2.1 命名

| 对象 | 规则 | 示例 |
|---|---|---|
| 表 | 小写下划线,系统表 `sys_` 前缀,业务表用模块前缀 | `sys_user`、`asset_item` |
| 主键 | `pk` 即 `id`,无需命名 | |
| 唯一索引 | `uk_<列>` | `uk_tenant_username` |
| 普通索引 | `idx_<列>` | `idx_tenant_dept` |
| 关系表 | `<主>_<从>` | `sys_user_role` |

### 2.2 公共字段

**租户业务表**必须包含:

```sql
`id`         BIGINT       NOT NULL COMMENT '主键(应用生成雪花ID)',
`tenant_id`  BIGINT       NOT NULL COMMENT '租户ID',
-- 业务字段 ...
`created_by` BIGINT       NULL     COMMENT '创建人',
`created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
`updated_by` BIGINT       NULL     COMMENT '更新人',
`updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
`deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
`version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
PRIMARY KEY (`id`)
```

**全局表**(不隔离租户)不含 `tenant_id`,其余相同。

**关系表、日志表**:不含 `deleted`/`version`,关系表硬删除,日志表只追加。

### 2.3 约定说明

- **ID**:应用生成雪花 ID(MyBatis-Plus `ASSIGN_ID`),不使用自增。JSON 输出时转字符串。系统种子数据使用 `< 10000` 的固定小 ID,与雪花 ID 永不冲突。
- **时间**:`DATETIME(3)` 存 **UTC**;JDBC 连接加 `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`。
- **逻辑删除与唯一索引**:`deleted` 不是布尔,而是 `0` 或本行 `id`,这样 `UNIQUE (tenant_id, username, deleted)` 在软删除后允许重新创建同名数据。实现方式见架构文档第 20 节第 3 条的待验证项。
- **状态字段**:`TINYINT`,`0` 启用 / `1` 停用,取值通过字典表约定。
- **枚举**:不使用 MySQL `ENUM`,用 `TINYINT` + 字典,避免 ALTER 代价。
- **JSON 列**:仅用于审计字段变更、预演结果、扩展信息等不参与关联和过滤的数据;需要过滤的字段拆成列。
- **数据分级**:含 `RESTRICTED` 级数据的列(手机号、证件号、密钥等)按架构文档第 9 节处理,密文列长度要为密文和 `keyId` 前缀预留空间(明文长度的约 2 倍加 64)。
- **字符串长度**:按业务取值,不滥用 `VARCHAR(255)`;所有索引列总长度注意 `utf8mb4` 的 4 字节。

### 2.4 租户隔离的表清单

**全局表(加入租户拦截器 `ignoreTable`)**:

`sys_tenant`、`sys_tenant_package`、`sys_package_menu`、`sys_menu`、`sys_dict_type`、`sys_dict_data`、`flyway_schema_history`、`flyway_schema_history_ext`

其余全部为租户表。**新增表默认是租户表**;若要新增全局表,必须同时修改忽略清单并通过评审。

## 3. Flyway 版本方案

### 3.1 文件位置与命名

核心迁移脚本放在 **`shi-module-system`** 里(M0 修正:不能放在发行版 `shi-server`,否则通过 starter 依赖核心的扩展项目拿不到迁移):

```
shi-module-system/src/main/resources/db/
├─ migration/                       # 所有环境必跑
│   ├─ V1.0.0.001__create_tenant_tables.sql
│   ├─ V1.0.0.002__create_dept_table.sql
│   └─ ...
└─ demo/                            # 仅 demo / 开发 profile 启用的演示数据
    └─ V1.0.0.900__demo_data.sql
```

命名格式:

```
V<主>.<次>.<修订>.<序号>__<英文蛇形描述>.sql
```

- 前三段是 **该脚本首次随之发布的产品版本**(语义化版本)。
- 第四段是该版本内的 **三位序号**,从 `001` 起,按合并顺序递增。
- 描述用英文小写下划线,动词开头:`create_` / `add_` / `alter_` / `drop_` / `seed_` / `backfill_`。
- 演示数据放独立目录,序号从 `900` 起,仅 `spring.flyway.locations` 加上 `classpath:db/demo` 的 profile 才执行。

Flyway 按数字逐段比较版本,`1.0.0.001` 与 `1.0.0.1` 等价,保持三位序号只是为了排序和阅读。

### 3.2 可重复脚本 `R__`

默认**不使用**。权限点、菜单这类会随版本增减的数据,同样用带版本号的增量脚本维护,便于审计「哪一版加了什么」。

### 3.3 配置

```yaml
spring:
  datasource:                       # 运行时账号:仅 DML
    url: jdbc:mysql://${DB_HOST}:3306/shi_saas?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=true
    username: ${DB_APP_USER}
    password: ${DB_APP_PASSWORD}
  flyway:
    enabled: true
    url: jdbc:mysql://${DB_HOST}:3306/shi_saas?connectionTimeZone=UTC
    user: ${DB_MIGRATE_USER}        # 迁移账号:DDL 权限,仅发布流水线/首次启动持有
    password: ${DB_MIGRATE_PASSWORD}
    locations: classpath:db/migration
    table: flyway_schema_history
    baseline-on-migrate: false
    validate-on-migrate: true
    out-of-order: false
    clean-disabled: true
    encoding: UTF-8
    connect-retries: 10
```

注意:

- 需要依赖 `flyway-core` 与 `flyway-mysql`。
- `clean-disabled` 在任何环境都保持 `true`;本地需要清库时手工操作。
- 若运维要求「应用启动不执行迁移」,将 `enabled: false`,改由发布流水线单独运行 Flyway CLI/Maven 插件,配置不变。

### 3.4 数据库账号

| 账号 | 权限 | 持有者 |
|---|---|---|
| `shi_migrator` | `ALL` on `shi_saas.*`(含 `CREATE`、`ALTER`、`DROP`、`TRIGGER`、`INDEX`) | 发布流水线 / 首次部署 |
| `shi_app` | `SELECT, INSERT, UPDATE, DELETE` on `shi_saas.*` | 应用运行时 |
| `shi_readonly` | `SELECT` | 报表、排障 |

应用被攻破时也无法 `DROP`/`ALTER` 表,也无法删除触发器。

### 3.5 MySQL 迁移编写规则

MySQL 的 DDL 会隐式提交,**不能回滚**。因此:

1. **一个脚本只做一件事**:建一组强相关的表,或一次 `ALTER`,或一批数据。
2. 建表一律 `CREATE TABLE IF NOT EXISTS`,让失败后 `flyway repair` 再重跑安全。
3. `ALTER TABLE` 一个脚本只放一条语句,并显式写 `ALGORITHM=INPLACE, LOCK=NONE`(或 `INSTANT`),不支持就在评审中说明原因。
4. 超过百万行的大表变更,用 gh-ost / pt-online-schema-change,Flyway 脚本只记录该变更的结果与说明,不得在发布窗口里直接锁表。
5. 数据迁移(`backfill_`)与结构变更分开脚本,大批量分批执行。
6. 脚本头部写注释:目的、影响表、是否可重复执行、关联需求编号。
7. **禁止**在脚本里使用环境相关值(域名、账号、密码)。需要的话用 Flyway 占位符或应用启动初始化器。

### 3.6 不停机变更:先扩后缩(expand / contract)

涉及改名、改类型、拆列时,分三个版本完成:

| 版本 | 动作 | 应用代码 |
|---|---|---|
| N | 新增列(可空)/新表,**不删旧的** | 同时写新旧,读旧 |
| N+1 | 回填存量数据,加约束 | 读新,继续写旧 |
| N+2 | 删除旧列/旧表 | 只用新 |

任何版本的应用都能与前一版本的数据库结构共存,这样滚动发布与回退应用才安全。

### 3.7 扩展项目的迁移(核心与扩展分离)

使用者的扩展项目(见架构文档第 4.3、4.4 节)拥有**独立的一套迁移**,不与核心共用版本空间:

| 项 | 核心 | 扩展 |
|---|---|---|
| 位置 | `classpath:db/migration` | `classpath:db/migration-ext` |
| 历史表 | `flyway_schema_history` | `flyway_schema_history_ext` |
| 版本号 | `V<主>.<次>.<修订>.<序号>` | 自由,建议沿用相同格式 |
| 表前缀 | `sys_` | 自有前缀(如 `crm_`、`asset_`),**禁止 `sys_`** |
| 执行顺序 | 先 | 后 |
| 控制者 | 核心项目 | 使用者 |

配置示例(扩展项目):

```yaml
shi:
  flyway:
    ext:
      enabled: true
      locations: classpath:db/migration-ext
      table: flyway_schema_history_ext
```

规则:

1. 扩展脚本**不得** `ALTER`/`DROP` 任何 `sys_` 表,也不得向其插入数据(CI 静态检查)。需要用户、部门等数据时,通过 `tenant_id`、`user_id`、`dept_id` 等**逻辑引用**公开表契约(架构文档第 4.4 节)。
2. 扩展表同样遵循本文第 2 节的命名与公共字段规范,默认是租户表,`TenantIsolationIT` 会扫描扩展的 Mapper。
3. 扩展需要写入菜单、字典等种子数据时,通过核心提供的 API(应用启动时的初始化器),而不是直接写 `sys_menu`,避免与核心版本的种子冲突。
4. 核心 `flyway_schema_history` 与扩展历史表都不在业务租户拦截范围内,加入 `ignoreTable`。
5. **装配方式(M0 已验证)**:`ShiFlywayAutoConfiguration` 创建 `shiCoreFlyway` 与 `shiExtFlyway` 两个 Bean,由 `ShiFlywayMigrator` 先后执行;Spring Boot 默认的单实例 Flyway 自动配置因已存在 `Flyway` Bean 而整体退让。配置前缀为 `shi.flyway.*`,应用的 `spring.flyway.enabled` 设为 `false`。
6. **扩展实例的基线(M0 发现)**:核心迁移先建好 schema,此时扩展自己的历史表还不存在,Flyway 会报"非空 schema 但没有历史表"。扩展实例因此配置 `baselineOnMigrate=true`、`baselineVersion=0`,历史表里会出现一行版本 `0` 的 `BASELINE` 记录。**扩展脚本版本必须大于 0**。
7. 扩展脚本中的违规(操作 `sys_` 表)会在启动时被 `ExtMigrationLinter` 拒绝,应用无法启动;由 `DemoPluginDbTest` 覆盖。

## 4. 发布流程与 CI

1. 迁移脚本随功能 PR 一起提交,**评审时必须有人专门看 SQL**。
2. CI 检查:
   - 版本号唯一且大于主干最新版本(脚本防冲突);
   - 已合并脚本的校验和未变化(防篡改);
   - 命名符合 `V<x>.<y>.<z>.<nnn>__*.sql`;
   - 新表带公共字段,租户表有 `tenant_id` 且在唯一索引中(静态规则检查);
   - Testcontainers MySQL:**空库迁移到最新**成功。
3. 发布前在 Testcontainers 里额外验证:**上一个正式版本 → 当前版本**升级(预置样例数据),结果可用。
4. 并行分支撞版本号:谁后合并谁在合并前重新编号;**发布 tag 之后,该版本内的脚本冻结**。
5. 生产发布顺序:备份 → 迁移账号执行迁移 → 部署新版本应用 → 冒烟 → 保留备份至少一个周期。

### 回滚策略

| 场景 | 做法 |
|---|---|
| 迁移脚本执行失败 | 修复原因,`flyway repair` 清理失败记录后重跑(因建表使用 `IF NOT EXISTS`) |
| 应用有 bug,结构无破坏 | 回退应用镜像,数据库保持(靠 expand/contract 保证兼容) |
| 数据被错误迁移 | 从发布前备份恢复,或编写新的修复迁移 |
| 想要「撤销」某脚本 | 不允许改旧脚本,写新脚本做反向变更 |

## 5. 迭代版本路线

| 版本 | 主题 | 新增/变更的表 |
|---|---|---|
| **1.0.0** | 基础底座(含字段级历史、委托身份预留、安全体检权限点) | `sys_tenant_package`、`sys_tenant`、`sys_dept`、`sys_user`、`sys_role`、`sys_user_role`、`sys_role_dept`、`sys_menu`、`sys_role_menu`、`sys_package_menu`、`sys_dict_type`、`sys_dict_data`、`sys_config`、`sys_audit_log`(含 `changes`、`actor_type`、`on_behalf_of`)、`sys_login_log`、`sys_job`、`sys_job_log`(全局表,见架构文档 5.2.1;迁移 `V1.0.0.013`/`014`)、`sys_file`(租户文件元数据,见文档 10;迁移 `V1.0.0.015`) + 种子数据 |
| **1.1.0** | 账号安全与权限透明 | `sys_user_password_history`、`sys_user_mfa`;`sys_user` 增加 `mfa_enabled`;密码策略写入 `sys_config`;权限诊断/视角预览的权限点(无新表) |
| **1.2.0** | 可信变更 | `sys_change_policy`、`sys_change_request`、`sys_change_approval`;`sys_audit_log` 增加 `change_request_id`;变更中心权限点(第 7.5 节) |
| **1.3.0** | 通用能力 | `sys_file_config`(对象存储配置)、`sys_notice`、`sys_notice_read`、`sys_import_task`、`sys_export_task`、`sys_api_key`、`sys_webhook`、`sys_webhook_log`、`sys_outbox`、`sys_tenant_quota` |
| **1.4.0** | 治理与体验 | `sys_audit_log` 增加 `prev_hash`、`hash`;`sys_access_review`、`sys_access_review_item`;`sys_user_view`(保存视图);审计保留策略 |
| **1.5.0** | 企业集成 | `sys_tenant_idp`(租户 SSO 配置)、`sys_user_social`、`sys_user_passkey` |
| **2.0.0** | 预留 | 破坏性清理(expand/contract 的收尾),需配套迁移指南 |

每个版本的 `<序号>` 从 `001` 起。下文给出 **1.0.0 的完整脚本**,以及 1.1.0 / 1.2.0 / 1.4.0 的示例以说明风格;1.3.0 之后的表在对应版本启动前补充详细设计。

## 6. 1.0.0 脚本清单

| 脚本 | 内容 |
|---|---|
| `V1.0.0.001__create_tenant_tables.sql` | 租户套餐、租户 |
| `V1.0.0.002__create_dept_table.sql` | 部门 |
| `V1.0.0.003__create_user_table.sql` | 用户 |
| `V1.0.0.004__create_role_tables.sql` | 角色、用户角色、角色部门 |
| `V1.0.0.005__create_menu_tables.sql` | 菜单、角色菜单、套餐菜单 |
| `V1.0.0.006__create_dict_tables.sql` | 字典类型、字典数据 |
| `V1.0.0.007__create_config_table.sql` | 参数配置 |
| `V1.0.0.008__create_log_tables.sql` | 审计日志、登录日志(含只追加触发器) |
| `V1.0.0.009__seed_base_data.sql` | 平台租户、套餐、根部门、内置角色、菜单、字典 |

### 6.1 `V1.0.0.001__create_tenant_tables.sql`

```sql
-- 目的:租户与套餐(全局表,不含 tenant_id)
-- 可重复执行:是(IF NOT EXISTS)

CREATE TABLE IF NOT EXISTS `sys_tenant_package` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `name`       VARCHAR(64)  NOT NULL COMMENT '套餐名称',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name` (`name`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户套餐';

CREATE TABLE IF NOT EXISTS `sys_tenant` (
  `id`            BIGINT       NOT NULL COMMENT '主键,即租户ID',
  `code`          VARCHAR(32)  NOT NULL COMMENT '租户编码(登录时使用,全局唯一)',
  `name`          VARCHAR(64)  NOT NULL COMMENT '租户名称',
  `package_id`    BIGINT       NOT NULL COMMENT '套餐ID',
  `contact_name`  VARCHAR(64)  NULL COMMENT '联系人',
  `contact_phone` VARCHAR(32)  NULL COMMENT '联系电话',
  `domain`        VARCHAR(128) NULL COMMENT '绑定域名',
  `max_users`     INT          NOT NULL DEFAULT -1 COMMENT '账号数量上限,-1不限',
  `expire_at`     DATETIME(3)  NULL COMMENT '过期时间(UTC),NULL永久有效',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`        VARCHAR(255) NULL COMMENT '备注',
  `created_by`    BIGINT       NULL COMMENT '创建人',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`    BIGINT       NULL COMMENT '更新人',
  `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`       BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`       INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code` (`code`, `deleted`),
  UNIQUE KEY `uk_domain` (`domain`, `deleted`),
  KEY `idx_package` (`package_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户';
```

### 6.2 `V1.0.0.002__create_dept_table.sql`

```sql
-- 目的:部门树(租户表)。ancestors 为祖先路径,形如 ',100,101,',用于子树查询

CREATE TABLE IF NOT EXISTS `sys_dept` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL COMMENT '租户ID',
  `parent_id`  BIGINT       NOT NULL DEFAULT 0 COMMENT '父部门ID,0为根',
  `ancestors`  VARCHAR(512) NOT NULL DEFAULT ',' COMMENT '祖先路径',
  `name`       VARCHAR(64)  NOT NULL COMMENT '部门名称',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `leader_id`  BIGINT       NULL COMMENT '负责人用户ID',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_parent_name` (`tenant_id`, `parent_id`, `name`, `deleted`),
  KEY `idx_tenant_parent` (`tenant_id`, `parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='部门';
```

### 6.3 `V1.0.0.003__create_user_table.sql`

```sql
-- 目的:用户(租户表)。密码仅存哈希,算法由 DelegatingPasswordEncoder 的前缀标识

CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`                   BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`            BIGINT       NOT NULL COMMENT '租户ID',
  `dept_id`              BIGINT       NULL COMMENT '所属部门ID',
  `username`             VARCHAR(64)  NOT NULL COMMENT '登录名(租户内唯一)',
  `password`             VARCHAR(255) NOT NULL COMMENT '密码哈希(含算法前缀)',
  `nickname`             VARCHAR(64)  NOT NULL COMMENT '昵称/姓名',
  `email`                VARCHAR(128) NULL COMMENT '邮箱',
  `mobile`               VARCHAR(32)  NULL COMMENT '手机号',
  `avatar`               VARCHAR(512) NULL COMMENT '头像地址',
  `status`               TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `must_change_password` TINYINT      NOT NULL DEFAULT 0 COMMENT '下次登录必须改密:0否 1是',
  `password_changed_at`  DATETIME(3)  NULL COMMENT '最近改密时间(UTC)',
  `failed_login_count`   INT          NOT NULL DEFAULT 0 COMMENT '连续失败登录次数',
  `locked_until`         DATETIME(3)  NULL COMMENT '锁定截止时间(UTC)',
  `last_login_at`        DATETIME(3)  NULL COMMENT '最近登录时间(UTC)',
  `last_login_ip`        VARCHAR(45)  NULL COMMENT '最近登录IP',
  `remark`               VARCHAR(255) NULL COMMENT '备注',
  `created_by`           BIGINT       NULL COMMENT '创建人',
  `created_at`           DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`           BIGINT       NULL COMMENT '更新人',
  `updated_at`           DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`              BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`              INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_username` (`tenant_id`, `username`, `deleted`),
  UNIQUE KEY `uk_tenant_mobile` (`tenant_id`, `mobile`, `deleted`),
  UNIQUE KEY `uk_tenant_email` (`tenant_id`, `email`, `deleted`),
  KEY `idx_tenant_dept` (`tenant_id`, `dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户';
```

> `mobile`、`email` 允许 `NULL`,MySQL 唯一索引允许多个 `NULL`,所以不填的用户不会冲突;应用层注意把空串规范化为 `NULL`。

### 6.4 `V1.0.0.004__create_role_tables.sql`

```sql
-- 目的:角色、用户-角色、角色-部门(自定义数据范围)
-- data_scope: 1全部 2本部门及以下 3仅本部门 4仅本人 5自定义

CREATE TABLE IF NOT EXISTS `sys_role` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL COMMENT '租户ID',
  `code`       VARCHAR(64)  NOT NULL COMMENT '角色编码(租户内唯一)',
  `name`       VARCHAR(64)  NOT NULL COMMENT '角色名称',
  `type`       TINYINT      NOT NULL DEFAULT 2 COMMENT '类型:1内置 2自定义',
  `data_scope` TINYINT      NOT NULL DEFAULT 4 COMMENT '数据范围:1全部 2本部门及以下 3仅本部门 4仅本人 5自定义',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_code` (`tenant_id`, `code`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色';

CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `tenant_id`  BIGINT      NOT NULL COMMENT '租户ID',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `role_id`    BIGINT      NOT NULL COMMENT '角色ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`user_id`, `role_id`),
  KEY `idx_role` (`role_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户-角色';

CREATE TABLE IF NOT EXISTS `sys_role_dept` (
  `tenant_id`  BIGINT      NOT NULL COMMENT '租户ID',
  `role_id`    BIGINT      NOT NULL COMMENT '角色ID',
  `dept_id`    BIGINT      NOT NULL COMMENT '部门ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`role_id`, `dept_id`),
  KEY `idx_dept` (`dept_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-部门(自定义数据范围)';
```

### 6.5 `V1.0.0.005__create_menu_tables.sql`

```sql
-- 目的:菜单/按钮目录(全局表)、角色-菜单(租户表)、套餐-菜单(全局表)
-- type: 1目录 2菜单 3按钮;permission 在按钮/菜单上定义,形如 system:user:create

CREATE TABLE IF NOT EXISTS `sys_menu` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `parent_id`  BIGINT       NOT NULL DEFAULT 0 COMMENT '父节点ID,0为根',
  `name`       VARCHAR(64)  NOT NULL COMMENT '名称(i18n key 或中文)',
  `type`       TINYINT      NOT NULL COMMENT '类型:1目录 2菜单 3按钮',
  `permission` VARCHAR(128) NULL COMMENT '权限标识',
  `path`       VARCHAR(200) NULL COMMENT '路由路径',
  `component`  VARCHAR(255) NULL COMMENT '前端组件路径',
  `icon`       VARCHAR(100) NULL COMMENT '图标',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `visible`    TINYINT      NOT NULL DEFAULT 1 COMMENT '是否显示:0否 1是',
  `keep_alive` TINYINT      NOT NULL DEFAULT 1 COMMENT '是否缓存:0否 1是',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_permission` (`permission`, `deleted`),
  KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='菜单与权限点(全局)';

CREATE TABLE IF NOT EXISTS `sys_role_menu` (
  `tenant_id`  BIGINT      NOT NULL COMMENT '租户ID',
  `role_id`    BIGINT      NOT NULL COMMENT '角色ID',
  `menu_id`    BIGINT      NOT NULL COMMENT '菜单ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`role_id`, `menu_id`),
  KEY `idx_menu` (`menu_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-菜单';

CREATE TABLE IF NOT EXISTS `sys_package_menu` (
  `package_id` BIGINT      NOT NULL COMMENT '套餐ID',
  `menu_id`    BIGINT      NOT NULL COMMENT '菜单ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`package_id`, `menu_id`),
  KEY `idx_menu` (`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='套餐-菜单(全局)';
```

### 6.6 `V1.0.0.006__create_dict_tables.sql`

```sql
-- 目的:字典(全局表)。租户自定义字典留待后续版本需要时再扩展

CREATE TABLE IF NOT EXISTS `sys_dict_type` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `type`       VARCHAR(100) NOT NULL COMMENT '字典类型编码',
  `name`       VARCHAR(100) NOT NULL COMMENT '字典名称',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type` (`type`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字典类型(全局)';

CREATE TABLE IF NOT EXISTS `sys_dict_data` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `dict_type`  VARCHAR(100) NOT NULL COMMENT '字典类型编码',
  `label`      VARCHAR(100) NOT NULL COMMENT '显示标签',
  `value`      VARCHAR(100) NOT NULL COMMENT '字典值',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `color`      VARCHAR(32)  NULL COMMENT '前端展示颜色',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type_value` (`dict_type`, `value`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字典数据(全局)';
```

### 6.7 `V1.0.0.007__create_config_table.sql`

```sql
-- 目的:租户级参数配置。sensitive=1 的值在接口返回时脱敏,在审计中不记录

CREATE TABLE IF NOT EXISTS `sys_config` (
  `id`           BIGINT        NOT NULL COMMENT '主键',
  `tenant_id`    BIGINT        NOT NULL COMMENT '租户ID',
  `config_key`   VARCHAR(128)  NOT NULL COMMENT '参数键',
  `config_value` VARCHAR(2048) NOT NULL COMMENT '参数值',
  `name`         VARCHAR(100)  NOT NULL COMMENT '参数名称',
  `sensitive`    TINYINT       NOT NULL DEFAULT 0 COMMENT '是否敏感:0否 1是',
  `remark`       VARCHAR(255)  NULL COMMENT '备注',
  `created_by`   BIGINT        NULL COMMENT '创建人',
  `created_at`   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`   BIGINT        NULL COMMENT '更新人',
  `updated_at`   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`      BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`      INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_key` (`tenant_id`, `config_key`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='参数配置';
```

### 6.8 `V1.0.0.008__create_log_tables.sql`

```sql
-- 目的:审计日志与登录日志(租户表,只追加)
-- 登录时租户编码无法解析的失败记录,tenant_id 记为 0

CREATE TABLE IF NOT EXISTS `sys_audit_log` (
  `id`            BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`     BIGINT       NOT NULL COMMENT '租户ID',
  `actor_type`    TINYINT      NOT NULL DEFAULT 1 COMMENT '执行者类型:1用户 2系统任务 3AI代理(预留)',
  `user_id`       BIGINT       NULL COMMENT '执行者ID(用户ID;系统任务为空)',
  `username`      VARCHAR(64)  NULL COMMENT '执行者登录名(冗余,防用户被删后无法追溯)',
  `on_behalf_of`  BIGINT       NULL COMMENT '被代表的用户ID(视角预览、跨租户切换、委托执行时填写)',
  `module`        VARCHAR(64)  NOT NULL COMMENT '模块',
  `action`        VARCHAR(128) NOT NULL COMMENT '操作描述',
  `op_type`       TINYINT      NOT NULL DEFAULT 4 COMMENT '操作类型:1新增 2修改 3删除 4其他',
  `biz_type`      VARCHAR(64)  NULL COMMENT '业务对象类型',
  `biz_id`        VARCHAR(64)  NULL COMMENT '业务对象ID',
  `http_method`   VARCHAR(10)  NULL COMMENT 'HTTP方法',
  `request_uri`   VARCHAR(255) NULL COMMENT '请求路径',
  `request_params` JSON        NULL COMMENT '请求摘要(已脱敏)',
  `changes`       JSON         NULL COMMENT '字段级变更 [{"field","label","old","new","level"}];RESTRICTED字段不记录原值,仅标记已变更',
  `client_ip`     VARCHAR(45)  NULL COMMENT '客户端IP',
  `user_agent`    VARCHAR(255) NULL COMMENT 'User-Agent',
  `trace_id`      VARCHAR(64)  NULL COMMENT '链路ID',
  `result_code`   INT          NOT NULL DEFAULT 0 COMMENT '结果码,0成功',
  `error_message` VARCHAR(500) NULL COMMENT '错误信息',
  `duration_ms`   INT          NULL COMMENT '耗时(毫秒)',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_time` (`tenant_id`, `created_at`),
  KEY `idx_tenant_user_time` (`tenant_id`, `user_id`, `created_at`),
  KEY `idx_tenant_biz` (`tenant_id`, `biz_type`, `biz_id`),
  KEY `idx_trace` (`trace_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='审计日志(只追加)';

CREATE TABLE IF NOT EXISTS `sys_login_log` (
  `id`          BIGINT      NOT NULL COMMENT '主键',
  `tenant_id`   BIGINT      NOT NULL DEFAULT 0 COMMENT '租户ID,无法解析时为0',
  `user_id`     BIGINT      NULL COMMENT '用户ID,账号不存在时为空',
  `username`    VARCHAR(64) NOT NULL COMMENT '尝试登录的用户名',
  `success`     TINYINT     NOT NULL COMMENT '是否成功:0否 1是',
  `fail_reason` VARCHAR(64) NULL COMMENT '失败原因编码',
  `client_ip`   VARCHAR(45) NULL COMMENT '客户端IP',
  `user_agent`  VARCHAR(255) NULL COMMENT 'User-Agent',
  `trace_id`    VARCHAR(64) NULL COMMENT '链路ID',
  `created_at`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_time` (`tenant_id`, `created_at`),
  KEY `idx_tenant_user` (`tenant_id`, `user_id`),
  KEY `idx_ip_time` (`client_ip`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录日志(只追加)';

-- 只追加:单语句触发器,无需 DELIMITER
DROP TRIGGER IF EXISTS `trg_audit_log_no_update`;
CREATE TRIGGER `trg_audit_log_no_update` BEFORE UPDATE ON `sys_audit_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_audit_log is append-only';

DROP TRIGGER IF EXISTS `trg_audit_log_no_delete`;
CREATE TRIGGER `trg_audit_log_no_delete` BEFORE DELETE ON `sys_audit_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_audit_log is append-only';

DROP TRIGGER IF EXISTS `trg_login_log_no_update`;
CREATE TRIGGER `trg_login_log_no_update` BEFORE UPDATE ON `sys_login_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_login_log is append-only';

DROP TRIGGER IF EXISTS `trg_login_log_no_delete`;
CREATE TRIGGER `trg_login_log_no_delete` BEFORE DELETE ON `sys_login_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_login_log is append-only';
```

> 局限:迁移账号仍可删除触发器。触发器防的是「运行时账号被攻破或代码 bug」;防篡改的更强保证来自 1.4.0 的哈希链,以及把审计同步到外部不可变存储。

### 6.9 `V1.0.0.009__seed_base_data.sql`

```sql
-- 目的:平台租户、内置套餐、根部门、内置角色、菜单权限点、基础字典
-- 注意:不创建任何用户。管理员由应用首次启动时通过环境变量或随机密码创建
-- 约定:种子数据使用 < 10000 的固定ID(雪花ID远大于此,不会冲突)

-- 1) 套餐与平台租户
INSERT INTO `sys_tenant_package` (`id`, `name`, `status`, `remark`)
VALUES (1, '平台内置套餐', 0, '包含全部菜单与权限点,仅平台租户使用');

INSERT INTO `sys_tenant` (`id`, `code`, `name`, `package_id`, `status`, `remark`)
VALUES (1, 'platform', '平台', 1, 0, '平台租户,id固定为1');

-- 2) 平台租户的根部门
INSERT INTO `sys_dept` (`id`, `tenant_id`, `parent_id`, `ancestors`, `name`, `sort`, `status`)
VALUES (100, 1, 0, ',', '平台总部', 0, 0);

-- 3) 菜单与权限点
--    type: 1目录 2菜单 3按钮
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `path`, `component`, `icon`, `sort`) VALUES
-- 目录
(1000, 0,    '系统管理',   1, NULL,                       '/system',                  NULL,                       'setting',  10),
(2000, 0,    '审计中心',   1, NULL,                       '/audit',                   NULL,                       'audit',    20),
-- 系统管理 > 菜单
(1001, 1000, '用户管理',   2, 'system:user:list',         '/system/user',             'system/user/index',        'user',     1),
(1002, 1000, '角色管理',   2, 'system:role:list',         '/system/role',             'system/role/index',        'team',     2),
(1003, 1000, '部门管理',   2, 'system:dept:list',         '/system/dept',             'system/dept/index',        'apartment',3),
(1004, 1000, '字典管理',   2, 'system:dict:list',         '/system/dict',             'system/dict/index',        'book',     4),
(1005, 1000, '参数配置',   2, 'system:config:list',       '/system/config',           'system/config/index',      'tool',     5),
(1006, 1000, '菜单管理',   2, 'system:menu:list',         '/system/menu',             'system/menu/index',        'menu',     6),
(1007, 1000, '租户管理',   2, 'system:tenant:list',       '/system/tenant',           'system/tenant/index',      'cluster',  7),
(1008, 1000, '租户套餐',   2, 'system:tenant-package:list','/system/tenant-package',  'system/tenant-package/index','gift',   8),
(1009, 1000, '安全体检',   2, 'system:security-check:view','/system/security-check', 'system/security-check/index','safety', 9),
-- 审计中心 > 菜单
(2001, 2000, '操作日志',   2, 'audit:operate-log:list',   '/audit/operate-log',       'audit/operate-log/index',  'file-text',1),
(2002, 2000, '登录日志',   2, 'audit:login-log:list',     '/audit/login-log',         'audit/login-log/index',    'login',    2);

-- 按钮权限点
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1101, 1001, '用户新增',   3, 'system:user:create',           1),
(1102, 1001, '用户修改',   3, 'system:user:update',           2),
(1103, 1001, '用户删除',   3, 'system:user:delete',           3),
(1104, 1001, '重置密码',   3, 'system:user:reset-password',   4),
(1201, 1002, '角色新增',   3, 'system:role:create',           1),
(1202, 1002, '角色修改',   3, 'system:role:update',           2),
(1203, 1002, '角色删除',   3, 'system:role:delete',           3),
(1204, 1002, '分配权限',   3, 'system:role:assign-menu',      4),
(1301, 1003, '部门新增',   3, 'system:dept:create',           1),
(1302, 1003, '部门修改',   3, 'system:dept:update',           2),
(1303, 1003, '部门删除',   3, 'system:dept:delete',           3),
(1401, 1004, '字典新增',   3, 'system:dict:create',           1),
(1402, 1004, '字典修改',   3, 'system:dict:update',           2),
(1403, 1004, '字典删除',   3, 'system:dict:delete',           3),
(1501, 1005, '参数新增',   3, 'system:config:create',         1),
(1502, 1005, '参数修改',   3, 'system:config:update',         2),
(1503, 1005, '参数删除',   3, 'system:config:delete',         3),
(1601, 1006, '菜单新增',   3, 'system:menu:create',           1),
(1602, 1006, '菜单修改',   3, 'system:menu:update',           2),
(1603, 1006, '菜单删除',   3, 'system:menu:delete',           3),
(1701, 1007, '租户新增',   3, 'system:tenant:create',         1),
(1702, 1007, '租户修改',   3, 'system:tenant:update',         2),
(1703, 1007, '租户删除',   3, 'system:tenant:delete',         3),
(1801, 1008, '套餐新增',   3, 'system:tenant-package:create', 1),
(1802, 1008, '套餐修改',   3, 'system:tenant-package:update', 2),
(1803, 1008, '套餐删除',   3, 'system:tenant-package:delete', 3),
-- data:unmask 是全局权限点(数据分级:查看 RESTRICTED 字段明文,每次使用都写审计),为便于授权暂挂在操作日志菜单下
(2101, 2001, '查看变更历史', 3, 'audit:history:view',         1),
(2102, 2001, '查看明文(数据分级)', 3, 'data:unmask',          2);

-- 4) 平台套餐包含全部菜单;普通租户套餐在运行时由平台管理员创建,
--    不应包含 1006(菜单管理)、1007(租户管理)、1008(租户套餐)、1009(安全体检) 及其按钮 16xx/17xx/18xx
INSERT INTO `sys_package_menu` (`package_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menu` WHERE `deleted` = 0;

-- 5) 平台租户的内置角色(租户管理员,全部数据范围)
INSERT INTO `sys_role` (`id`, `tenant_id`, `code`, `name`, `type`, `data_scope`, `sort`, `status`, `remark`)
VALUES (1, 1, 'tenant_admin', '租户管理员', 1, 1, 0, 0, '内置角色,不可删除');

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`)
SELECT 1, 1, `id` FROM `sys_menu` WHERE `deleted` = 0;

-- 6) 基础字典
INSERT INTO `sys_dict_type` (`id`, `type`, `name`, `remark`) VALUES
(1, 'sys_common_status', '通用状态', '0启用 1停用'),
(2, 'sys_data_scope',    '数据范围', '角色数据权限范围');

INSERT INTO `sys_dict_data` (`id`, `dict_type`, `label`, `value`, `sort`, `color`) VALUES
(1,  'sys_common_status', '启用', '0', 1, 'success'),
(2,  'sys_common_status', '停用', '1', 2, 'default'),
(11, 'sys_data_scope',    '全部数据',       '1', 1, NULL),
(12, 'sys_data_scope',    '本部门及以下',   '2', 2, NULL),
(13, 'sys_data_scope',    '仅本部门',       '3', 3, NULL),
(14, 'sys_data_scope',    '仅本人',         '4', 4, NULL),
(15, 'sys_data_scope',    '自定义部门',     '5', 5, NULL);
```

> 新租户开通时的角色、部门、菜单授权由应用代码按套餐克隆生成,**不写在 SQL 里**。

## 7. 示例:后续版本的写法

### 7.1 `V1.1.0.001__create_user_mfa_table.sql`(新增表)

```sql
-- 目的:用户 TOTP 二次验证。secret 必须应用层加密后存储
CREATE TABLE IF NOT EXISTS `sys_user_mfa` (
  `id`            BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`     BIGINT       NOT NULL COMMENT '租户ID',
  `user_id`       BIGINT       NOT NULL COMMENT '用户ID',
  `type`          TINYINT      NOT NULL DEFAULT 1 COMMENT '类型:1 TOTP',
  `secret_cipher` VARCHAR(512) NOT NULL COMMENT '加密后的密钥',
  `recovery_codes` JSON        NULL COMMENT '恢复码哈希列表',
  `verified_at`   DATETIME(3)  NULL COMMENT '首次验证通过时间(UTC)',
  `created_by`    BIGINT       NULL COMMENT '创建人',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`    BIGINT       NULL COMMENT '更新人',
  `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`       BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`       INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_user_type` (`tenant_id`, `user_id`, `type`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户二次验证';
```

### 7.2 `V1.1.0.002__add_user_mfa_enabled.sql`(改表:一个脚本一条语句)

```sql
-- 目的:用户表增加 MFA 启用标记。新增可空/带默认值列,使用 INSTANT 不锁表
ALTER TABLE `sys_user`
  ADD COLUMN `mfa_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '是否启用二次验证:0否 1是' AFTER `must_change_password`,
  ALGORITHM=INSTANT;
```

### 7.3 `V1.1.0.003__seed_user_mfa_menus.sql`(新增权限点)

```sql
-- 目的:新增个人安全中心的权限点(增量种子,不改旧脚本)
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1105, 1001, '管理用户MFA', 3, 'system:user:manage-mfa', 5);

-- 平台套餐同步获得新权限点;其他套餐由平台管理员自行勾选
INSERT INTO `sys_package_menu` (`package_id`, `menu_id`) VALUES (1, 1105);
-- 内置租户管理员角色同步获得
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`) VALUES (1, 1, 1105);
```

> 新租户在开通时按套餐克隆 `tenant_admin`,已存在租户的内置管理员角色要补授新权限点——这类**对存量租户的数据补齐**应该写成单独的 `backfill_` 脚本,并按租户批量执行。

### 7.4 1.4.0 审计增强的写法(expand 阶段)

```sql
-- V1.4.0.001__add_audit_log_hash_columns.sql
ALTER TABLE `sys_audit_log`
  ADD COLUMN `prev_hash` CHAR(64) NULL COMMENT '上一条日志哈希(同租户链)' AFTER `duration_ms`,
  ADD COLUMN `hash`      CHAR(64) NULL COMMENT '本条哈希 = SHA-256(prev_hash || 规范化内容)' AFTER `prev_hash`,
  ALGORITHM=INSTANT;
```

之后应用开始写入哈希;历史数据是否补算由 `backfill_` 脚本或离线任务决定;确认全部就绪后,再加 `NOT NULL` 约束(contract 阶段)。

### 7.5 1.2.0「可信变更」的表设计(设计冻结,版本启动时按此落地)

对应架构文档第 10 节。变更流水线的数据落在三张租户表,加审计表的一个关联列。

**`V1.2.0.001__create_change_tables.sql`**

```sql
-- 目的:变更策略、变更请求、审批记录(租户表)

CREATE TABLE IF NOT EXISTS `sys_change_policy` (
  `id`                 BIGINT        NOT NULL COMMENT '主键',
  `tenant_id`          BIGINT        NOT NULL COMMENT '租户ID',
  `name`               VARCHAR(100)  NOT NULL COMMENT '策略名称',
  `action_code`        VARCHAR(128)  NOT NULL COMMENT '动作编码,对应 @ChangeAction.code;支持末尾通配,如 contract.*',
  `condition_expr`     VARCHAR(1000) NULL COMMENT '条件表达式(只读SpEL),为空表示该动作一律适用',
  `approver_type`      TINYINT       NOT NULL DEFAULT 1 COMMENT '审批人类型:1角色 2指定用户 3申请人部门负责人',
  `approver_id`        BIGINT        NULL COMMENT '角色ID或用户ID;类型3时为空',
  `required_approvals` INT           NOT NULL DEFAULT 1 COMMENT '所需通过人数',
  `require_reason`     TINYINT       NOT NULL DEFAULT 1 COMMENT '申请时必须填写理由:0否 1是',
  `expire_hours`       INT           NOT NULL DEFAULT 72 COMMENT '请求有效期(小时)',
  `undo_window_hours`  INT           NOT NULL DEFAULT 24 COMMENT '执行后可撤销窗口(小时),0表示不允许撤销',
  `sort`               INT           NOT NULL DEFAULT 0 COMMENT '匹配顺序,小的优先,命中即止',
  `status`             TINYINT       NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `created_by`         BIGINT        NULL COMMENT '创建人',
  `created_at`         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`         BIGINT        NULL COMMENT '更新人',
  `updated_at`         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`            BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`            INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_action` (`tenant_id`, `action_code`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='变更审批策略';

-- status: 0待审批 1已通过 2已执行 3已拒绝 4已撤回 5已过期 6执行失败 7已撤销
-- risk:   1低 2中 3高 4极高
CREATE TABLE IF NOT EXISTS `sys_change_request` (
  `id`                BIGINT        NOT NULL COMMENT '主键',
  `tenant_id`         BIGINT        NOT NULL COMMENT '租户ID',
  `action_code`       VARCHAR(128)  NOT NULL COMMENT '动作编码',
  `policy_id`         BIGINT        NULL COMMENT '命中的策略ID,未经审批直接执行的不会产生请求',
  `risk`              TINYINT       NOT NULL DEFAULT 2 COMMENT '风险等级:1低 2中 3高 4极高',
  `biz_type`          VARCHAR(64)   NULL COMMENT '业务对象类型',
  `biz_id`            VARCHAR(64)   NULL COMMENT '业务对象ID',
  `title`             VARCHAR(200)  NOT NULL COMMENT '请求标题(给审批人看)',
  `reason`            VARCHAR(500)  NULL COMMENT '申请理由',
  `command_json`      JSON          NOT NULL COMMENT '命令参数;RESTRICTED字段以密文保存',
  `preview_json`      JSON          NULL COMMENT '预演结果:影响条数与字段差异(已按数据分级脱敏)',
  `base_version`      INT           NULL COMMENT '申请时目标记录的乐观锁版本,执行前校验',
  `status`            TINYINT       NOT NULL DEFAULT 0 COMMENT '状态:0待审批 1已通过 2已执行 3已拒绝 4已撤回 5已过期 6执行失败 7已撤销',
  `requester_type`    TINYINT       NOT NULL DEFAULT 1 COMMENT '申请者类型:1用户 2系统任务 3AI代理(预留)',
  `requester_id`      BIGINT        NULL COMMENT '申请者ID',
  `on_behalf_of`      BIGINT        NULL COMMENT '被代表的用户ID',
  `approved_count`    INT           NOT NULL DEFAULT 0 COMMENT '已通过人数',
  `expire_at`         DATETIME(3)   NOT NULL COMMENT '请求过期时间(UTC)',
  `executed_at`       DATETIME(3)   NULL COMMENT '执行时间(UTC)',
  `error_message`     VARCHAR(500)  NULL COMMENT '执行失败原因',
  `undo_deadline_at`  DATETIME(3)   NULL COMMENT '可撤销截止时间(UTC)',
  `undone_at`         DATETIME(3)   NULL COMMENT '撤销时间(UTC)',
  `undone_by`         BIGINT        NULL COMMENT '撤销人',
  `created_at`        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_at`        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `version`           INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本(防并发审批)',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_status_time` (`tenant_id`, `status`, `created_at`),
  KEY `idx_tenant_requester` (`tenant_id`, `requester_id`, `status`),
  KEY `idx_tenant_biz` (`tenant_id`, `biz_type`, `biz_id`),
  KEY `idx_expire` (`status`, `expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='变更请求';

CREATE TABLE IF NOT EXISTS `sys_change_approval` (
  `id`          BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`   BIGINT       NOT NULL COMMENT '租户ID',
  `request_id`  BIGINT       NOT NULL COMMENT '变更请求ID',
  `approver_id` BIGINT       NOT NULL COMMENT '审批人ID',
  `decision`    TINYINT      NOT NULL COMMENT '决定:1通过 2拒绝',
  `comment`     VARCHAR(500) NULL COMMENT '审批意见',
  `decided_at`  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '审批时间(UTC)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_request_approver` (`request_id`, `approver_id`),
  KEY `idx_tenant_approver` (`tenant_id`, `approver_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='变更审批记录(只追加)';
```

**`V1.2.0.002__add_audit_log_change_request_id.sql`**

```sql
-- 目的:审计日志关联到变更请求,便于从审批追溯到执行结果
ALTER TABLE `sys_audit_log`
  ADD COLUMN `change_request_id` BIGINT NULL COMMENT '关联变更请求ID' AFTER `biz_id`,
  ALGORITHM=INSTANT;
```

**`V1.2.0.003__add_audit_log_change_request_index.sql`**

```sql
ALTER TABLE `sys_audit_log`
  ADD KEY `idx_change_request` (`change_request_id`),
  ALGORITHM=INPLACE, LOCK=NONE;
```

**`V1.2.0.004__seed_change_center_menus.sql`**(增量种子,id 段 3000–3199)

```sql
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `path`, `component`, `icon`, `sort`) VALUES
(3000, 0,    '变更中心', 1, NULL,                     '/change',          NULL,                       'swap',  30),
(3001, 3000, '审批箱',   2, 'change:request:list',    '/change/requests', 'change/request/index',     'inbox', 1),
(3002, 3000, '变更策略', 2, 'change:policy:list',     '/change/policies', 'change/policy/index',      'safety-certificate', 2);

INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(3101, 3001, '审批',     3, 'change:request:approve', 1),
(3102, 3001, '撤回申请', 3, 'change:request:cancel',  2),
(3103, 3001, '撤销已执行变更', 3, 'change:request:undo', 3),
(3201, 3002, '策略新增', 3, 'change:policy:create',   1),
(3202, 3002, '策略修改', 3, 'change:policy:update',   2),
(3203, 3002, '策略删除', 3, 'change:policy:delete',   3);

-- 平台套餐与平台租户内置管理员角色同步获得
INSERT INTO `sys_package_menu` (`package_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menu` WHERE `id` BETWEEN 3000 AND 3199;

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`)
SELECT 1, 1, `id` FROM `sys_menu` WHERE `id` BETWEEN 3000 AND 3199;
```

设计说明:

- **策略匹配**:同一 `action_code` 下按 `sort` 升序,第一个条件成立的策略生效;无策略命中则直接执行(仍有审计)。
- **条件表达式**:仅可读取命令参数与目标记录的只读视图,例如 `#cmd.amount > 100000`;使用 `SimpleEvaluationContext`,禁止类型引用、构造器与任意方法调用。
- **并发审批**:`sys_change_request.version` 乐观锁加 `uk_request_approver` 唯一约束,防止同一人重复审批或并发超额通过。
- **失效处理**:定时任务扫描 `idx_expire`,把过期的待审批请求置为「已过期」。
- **数据分级**:`command_json` 中 `RESTRICTED` 字段以密文保存;`preview_json` 按分级脱敏后再保存。
- **撤销**:依据执行时写入审计的 `changes` 做反向更新,仅在目标当前值仍等于变更后的值时允许;`RESTRICTED` 字段不可自动撤销。

## 8. 实体关系概览

```
sys_tenant_package ──< sys_tenant
sys_tenant_package >──< sys_menu            (sys_package_menu)

sys_tenant ──< sys_dept        (树:parent_id / ancestors)
sys_tenant ──< sys_user  >── sys_dept
sys_tenant ──< sys_role
sys_user  >──< sys_role          (sys_user_role)
sys_role  >──< sys_menu          (sys_role_menu,授权 ⊆ 套餐菜单)
sys_role  >──< sys_dept          (sys_role_dept,自定义数据范围)
sys_tenant ──< sys_config / sys_audit_log / sys_login_log
sys_dict_type ──< sys_dict_data  (全局)

1.2.0 起:
sys_change_policy  ──(action_code 匹配)──> sys_change_request ──< sys_change_approval
sys_change_request ──(change_request_id)──< sys_audit_log
```

## 9. 检查清单(提交迁移 PR 前自检)

- [ ] 文件名符合 `V<x>.<y>.<z>.<nnn>__<desc>.sql`,版本唯一且递增
- [ ] 一个脚本只做一件事;`ALTER` 只含一条语句并指定 `ALGORITHM`
- [ ] `CREATE TABLE` 使用 `IF NOT EXISTS`
- [ ] 租户表含 `tenant_id`,且在租户内唯一的索引里包含 `tenant_id`
- [ ] 公共字段齐全(租户表/全局表区分正确)
- [ ] 新增全局表时已更新租户拦截器忽略清单
- [ ] 数据补齐与结构变更分脚本;大表有分批/在线工具方案
- [ ] 脚本里没有密码、密钥、环境相关值
- [ ] 与上一版本数据库结构兼容(滚动发布与回退可行)
- [ ] Testcontainers 空库迁移与升级测试通过
