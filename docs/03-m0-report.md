# shi-saas M0 落地报告

> 日期:2026-10-18 · 对应设计:[01-架构设计](01-architecture.md)、[02-数据库与 Flyway](02-database-flyway.md)

M0 的目标是:把工程骨架搭起来,并**用真实运行**验证设计里标注为「待验证」的事项。本报告记录交付物、验证方式与结果、过程中发现并修正的问题,以及尚未完成的部分。

## 1. 交付物

```
D:\Work\SHI
├─ pom.xml                          父 POM(Spring Boot 3.5.16,Java 17)
├─ shi-common/                      R / ErrorCode / ShiException
├─ shi-framework/                   租户、MyBatis-Plus、双 Flyway、Web 层、MapStruct 配置(含自动配置)
├─ shi-module-system/               租户/部门实体与接口(部门为端到端示范)+ 1.0.0 的 9 个迁移脚本
├─ shi-spring-boot-starter/         使用者唯一需要依赖的聚合 starter
├─ shi-test/                        测试套件:临时库、表结构检查、租户隔离验证、架构规则
├─ shi-server/                      官方发行版(fat jar)
├─ examples/shi-demo-ext/           示例扩展项目:只依赖 starter,带自己的扩展迁移与业务表
├─ web/                             标准 Vue 项目(npm);早期的 pnpm 工作区已在 M1 合并,见 docs/05
├─ deploy/local/dev-mysql-setup.sql 本地 MySQL 账号准备脚本
├─ .github/workflows/ci.yml         CI(后端含真实 MySQL 服务,前端类型检查/测试/构建)
└─ docs/
```

## 2. 如何运行

### 后端测试(需要一个 MySQL)

集成测试需要一个能创建/删除库的 MySQL 账号,通过环境变量传入(测试会建一个随机名称的临时库,JVM 退出时删除):

```bash
export SHI_IT_MYSQL_ADMIN_URL="jdbc:mysql://127.0.0.1:3306/"
export SHI_IT_MYSQL_ADMIN_USER="shi_it"
export SHI_IT_MYSQL_ADMIN_PASSWORD="你的口令"
mvn clean test
```

- 账号准备:用 root 执行 [deploy/local/dev-mysql-setup.sql](../deploy/local/dev-mysql-setup.sql),它创建只能操作 `shi_it_*` 临时库的 `shi_it` 账号。口令不要提交到仓库。
- 没有设置这些变量、也没有 Docker 时,数据库相关测试会被**跳过**(不是失败),其余测试照常运行。
- 本机的 MySQL 服务如果需要管理员权限才能启动,可以用本机安装的 `mysqld` 起一个不依赖服务的临时实例(M0 验证时就是这样做的):

  ```bash
  mysqld --no-defaults --initialize-insecure --basedir=<MySQL安装目录> --datadir=<临时目录>/data
  mysqld --no-defaults --basedir=<MySQL安装目录> --datadir=<临时目录>/data \
         --port=3307 --bind-address=127.0.0.1 --mysqlx=OFF --skip-log-bin
  ```

  该实例 root 无密码、只监听 127.0.0.1,仅用于本地测试,用完关闭并删除目录。

### 运行发行版

```bash
mvn -DskipTests package
SHI_DB_URL="jdbc:mysql://127.0.0.1:3306/shi_saas?connectionTimeZone=UTC&useSSL=false&allowPublicKeyRetrieval=true" \
SHI_DB_USER=shi_app SHI_DB_PASSWORD=*** \
java -jar shi-server/target/shi-server-1.0.0-SNAPSHOT.jar --spring.profiles.active=dev
```

- `dev` profile 会启用 `X-Tenant-Id` 请求头指定租户(M0 无认证的临时手段,**生产禁用**,M1 移除)。
- 生产应让迁移账号与运行账号分离:设置 `SHI_FLYWAY_URL/USER/PASSWORD`。

### 前端

```bash
cd web
npm install
npm run typecheck && npm test && npm run build
npm run dev        # 需要后端以 dev profile 运行在 8080 端口
```

## 3. 验证结果

在 MySQL 8.0.41 上运行 `mvn clean test`:**33 项后端测试全部通过**;前端 `typecheck`、8 项单测、库与壳应用构建全部通过。发行版 fat jar 另做了一次真实启动的 curl 冒烟。

| 验证事项 | 方式 | 结果 |
|---|---|---|
| 9 个 1.0.0 迁移脚本在真实 MySQL 上按序执行 | `ShiServerDbTest` + 冒烟查看 `flyway_schema_history` | 通过 |
| SQL 里不创建任何用户 | 测试断言 `sys_user` 为空 | 通过 |
| 表结构与租户忽略清单一致 | `TenantSchemaLint` | 通过 |
| 审计/登录日志只追加(触发器) | 测试 UPDATE / DELETE 被拒绝 | 通过 |
| 逻辑删除写成本行 id,且可重建同名数据 | 离线 `LogicDeleteSqlTest` + 真实库 | 通过 |
| 租户隔离:跨租户读/改/删表现为"不存在";列表只含本租户 | `ShiServerDbTest` | 通过 |
| 遍历所有 Mapper 验证隔离(含扩展项目) | `TenantIsolationVerifier` | 通过 |
| 客户端伪造 `id/tenantId/ancestors/deleted/status` 被忽略 | 测试 + curl | 通过 |
| 乐观锁拒绝基于旧版本的更新 | 测试 | 通过 |
| `Long` 以字符串返回;统一错误体带 `traceId` | 测试 + curl | 通过 |
| 无租户上下文 fail closed(401,码 3000) | 测试 + curl | 通过 |
| MapStruct + Lombok + 组合注解可用,漏映射编译失败 | 编译,检查生成代码 | 通过 |
| 核心 + 扩展两套 Flyway,各一张历史表,先核心后扩展 | `DemoExtDbTest` | 通过(见发现 3) |
| 扩展脚本操作 `sys_` 表在启动时被拒绝 | `DemoExtDbTest` + `ExtMigrationLinterTest` | 通过 |
| 扩展项目只依赖 starter 即可获得租户隔离等能力 | `shi-demo-ext` | 通过 |
| 架构规则:Controller 不用 Entity/Mapper、禁用 BeanUtils、实体继承基类 | ArchUnit | 通过 |
| OpenAPI 文档与健康检查可访问 | 测试 + curl | 通过 |
| 前端库构建,壳应用以依赖方式注入路由与菜单 | `admin-core` 单测 + 构建 | 通过 |

## 4. M0 发现并修正的问题

这些都是「设计在纸面上成立、真跑起来才暴露」的问题,正是 M0 的价值。

1. **核心迁移放错了模块**:原设计把迁移放在发行版 `shi-server`,但扩展项目通过 starter 依赖核心时拿不到发行版里的脚本。已移到 `shi-module-system`,文档已同步。
2. **自动配置漏扫 `convert` 包**:MapStruct 生成的实现类是 `@Component`,放在 `convert` 包,而模块自动配置只扫了 `controller`/`service`,导致启动失败。已补上,并有端到端测试覆盖。
3. **扩展 Flyway 的基线**:核心先建 schema 后,扩展自己的历史表不存在,Flyway 报"非空 schema 但没有历史表"。扩展实例改为 `baselineOnMigrate=true, baselineVersion=0`,扩展脚本版本必须大于 0。文档 02 第 3.7 节已记录。
4. **业务异常被框架包装**:`ShiException` 从 MyBatis 拦截器里抛出后被包了一层,全局异常处理器没认出来,"缺少租户"变成了 500。现在沿异常链找回业务异常。
5. **测试陷阱**:`SpringApplicationBuilder.properties()` 是最低优先级,会被 `application.yml` 盖掉(导致连到没启动的库、重试 8 分钟);改用命令行参数,并在测试里关闭重试。
6. **Windows 日志乱码**:控制台默认 GBK;已在 `application.yml` 设置 `logging.charset` 为 UTF-8。用 curl 在 Windows 终端提交中文 JSON 也可能因终端编码变成 400,属终端问题,与服务无关(自动化测试里中文正常)。

## 5. 与设计的偏差、已知差距

| 项 | 说明 | 计划 |
|---|---|---|
| JDK 17 而非 21 | 本机只有 17;Boot 3.5 支持 17 | 装好 21 后改根 pom 的 `java.version` 与 CI |
| MySQL 8.0.41 而非 8.4 | 本机版本 | 在 8.4 上再跑一遍(CI 使用 8.4 服务容器) |
| Docker / Testcontainers 路径 | 按你的选择暂不做 Docker;`MySqlTestDatabase` 的 Testcontainers 回退写好但**未实际运行** | 有 Docker 环境时验证 |
| ~~无认证~~ | M0 只有开发用的 `X-Tenant-Id` 过滤器 | **已在 M1 解决**:Spring Security、会话、CSRF,该过滤器已移除,见 [04-M1 落地报告](04-m1-report.md) |
| ~~未接 Redis~~ | M0 暂未使用 | **已在 M1 解决**:会话与限流使用 Redis(验证用 5.0.9,设计目标 7) |
| 前端类型来自源码 | `admin-core` 未生成 `.d.ts` | 发布为 npm 包前补 |
| Ant Design Vue 打包体积 | 壳应用主包约 870KB(未按需引入) | 接入按需引入/组件解析插件 |
| ESLint | 只配置了 Prettier 与类型检查 | M1 补 ESLint(含禁用 `v-html`) |
| OpenAPI 生成客户端 | `api-client` 为手写最小版 | M1 接入 `openapi-typescript` 并在 CI 校验无差异 |
| japicmp 兼容检查 | 依赖已选定,尚未接入 | 1.0 发布前接入 |
| 审计 AOP、`@DataClass`、安全体检 | 属于 1.0.0 范围,M0 未实现(只有表与权限点) | M1 |

## 6. 建议的 M1 拆分

1. **认证与会话**:Spring Security、Redis 会话、CSRF、登录/登出、初始管理员、登录日志与限流;移除开发租户头。
2. **权限**:`@ss.has`、角色/菜单/套餐授权、数据权限拦截器、授权矩阵测试。
3. **审计与字段级历史**:`@AuditLog`、`AuditDiff`、历史查询接口与前端 `AuditHistoryDrawer`。
4. **数据分级**:`@DataClass`、响应脱敏、审计/日志处理、加密类型处理器、覆盖率测试。
5. **系统管理页面**:用户、角色、部门、菜单、字典、参数(前端 `ProTable`/`ProForm`)。
6. **安全体检页与 SPI**:`SecurityCheckContributor` 等扩展点,japicmp 接入。

其中 1、2 是后续所有工作的前提,建议先做;3、4 可以并行。
