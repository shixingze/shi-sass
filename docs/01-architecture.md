# shi-saas 架构设计

> 状态:**定稿 v1.0 · M0、M1(认证与权限)已落地并验证**(验证结果见第 20 节、[03-M0 落地报告](03-m0-report.md)、[04-M1 落地报告](04-m1-report.md)) · 日期:2026-10-18
> 配套文档:[02-数据库与 Flyway 迭代方案](02-database-flyway.md)

## 1. 定位与原则

### 1.1 一句话定位

> **可以长期升级、安全可验证、每次变更都可信的企业级多租户底座。**

它不是「又一个后台脚手架」。传统开源后台的共同短板是:二次开发后无法升级、多租户与权限只是"能用"、安全靠默认值碰运气、没有测试、变更不可预演不可追溯。本项目围绕三根支柱解决这些问题:

| 支柱 | 含义 | 落点 |
|---|---|---|
| **可升级** | 业务代码在核心之外,升级核心 = 改一个版本号 | starter + 扩展契约 + 独立的扩展迁移(第 4 节) |
| **可验证** | 租户隔离、越权、迁移、依赖兼容都有自动化证据 | `shi-test` 测试套件 + 安全体检(第 12、17 节) |
| **可信变更** | 变更可追溯、可预演、可按策略审批、可撤销,人和自动化同等受控 | 字段级历史、数据分级、变更流水线、权限透明(第 8–11 节) |

### 1.2 设计原则

1. **主流技术,边界清晰**:不自研框架,新概念只在能解决真实痛点处引入。
2. **安全默认开启**:多租户隔离、数据权限、审计、CSRF/XSS 防护不是可选项。
3. **部署精简**:后端一个 jar + 前端静态站点 + MySQL + Redis,`docker compose up` 即可运行。
4. **可验证**:关键安全行为有自动化测试,并随核心发布给使用者。
5. **约定优于配置**:统一的表规范、包结构、接口规范、权限标识规范。
6. **先留口子,再做功能**:后续能力(委托身份、变更审批等)在 1.0 的数据模型里预留位置,避免日后破坏性改动。

### 1.3 非目标

- 微服务拆分、服务网格
- 插件市场、完整低代码平台、运行时 Schema 派生
- 自研授权引擎(使用 Spring Security 方法级鉴权 + SQL 拦截器)
- 重型 BPMN 工作流引擎(变更审批是轻量的横切机制,见第 10 节)

## 2. 技术选型

| 层 | 选型 | 说明 |
|---|---|---|
| 语言/运行时 | JDK 21(LTS) | 虚拟线程,同步风格写代码也能高并发 |
| 框架 | Spring Boot 3.x(当前稳定 patch) | Boot 4 升级单独评估 |
| 安全 | Spring Security 6 | 认证、会话、CSRF、方法级鉴权 |
| 会话 | Spring Session + Redis | 服务端会话,可随时吊销、踢人下线 |
| ORM | MyBatis-Plus 3.5.x | 租户/数据权限拦截器、乐观锁、分页 |
| 对象转换 | MapStruct 1.6.x | 编译期生成转换代码,无反射;Req/Resp ↔ Entity,见第 4.5 节 |
| 数据库 | MySQL 8.4(LTS) | InnoDB,utf8mb4 |
| 迁移 | Flyway(+ `flyway-mysql`) | 核心与扩展各一套,见文档 02 |
| 缓存/锁 | Redis 7 | 会话、缓存、限流、分布式锁 |
| 接口文档 | springdoc-openapi | 同时用于前端 TS 客户端生成 |
| 前端 | Vue 3.5 + TypeScript + Vite | `<script setup>` |
| UI 库 | Ant Design Vue 4.x | 主题用 design token,支持暗色 |
| 前端状态/路由 | Pinia + Vue Router 4 | 动态路由由后端菜单生成 |
| 包管理 | npm | 前端为单个标准 Vue 项目 |
| 可观测 | Spring Actuator + OpenTelemetry | traceId、tenantId 写入日志 MDC |
| 兼容性检查 | japicmp(Maven 插件) | 检查公开 API 的二进制兼容 |
| 测试 | JUnit 5、Testcontainers(MySQL/Redis)、ArchUnit、Vitest、Playwright | |
| 构建 | Maven | 多模块,父 POM 统一依赖版本 |

### M0 锁定版本(2026-10-18 在 Maven Central / npm 核对)

| 项 | 版本 | 备注 |
|---|---|---|
| JDK | 17(目标 21) | 本机仅有 17;Spring Boot 3.5 支持 17。虚拟线程等 21 特性待升级后启用 |
| Spring Boot | 3.5.16 | Boot 4.x 已发布,升级单独评估 |
| MyBatis-Plus | 3.5.17 | `mybatis-plus-spring-boot3-starter` + `mybatis-plus-jsqlparser` |
| MapStruct | 1.6.3 | 配合 `lombok-mapstruct-binding` 0.2.0 |
| Flyway | 11.7.2 | 由 Spring Boot BOM 管理(Maven Central 上已有 13.x,暂不越过 Boot 管理版本) |
| MySQL 驱动 | 9.7.0 | 由 Boot BOM 管理 |
| springdoc | 2.9.1 | Boot 3 对应 2.x(3.x 面向 Boot 4) |
| ArchUnit | 1.5.1 | |
| Testcontainers | 1.21.4 | 由 Boot BOM 管理 |
| MySQL(验证用) | 8.0.41 | 设计目标 8.4,待验证 |
| Node / npm | Node ≥ 20.19 或 ≥ 22.12 / npm 10 | Vite 8 的要求 |
| Vue / Vue Router / Pinia | 3.5.44 / 5.4.0 / 4.1.0 | |
| Ant Design Vue | 4.2.6 | |
| Vite / Vitest / vue-tsc | 8.3.4 / 5.0.5 / 3.3.13 | |
| TypeScript | 5.9.x | 有 7.x 版本,但 `vue-tsc` 链路更稳妥的是 5.9,暂不升 |

## 3. 总体形态

```
 Browser (Vue3 SPA)
      │ HTTPS
      ▼
 Nginx（托管前端 dist，`/api` 同源反代）
      │
      ▼
 ┌──────────── shi-server（官方发行版:单个 Spring Boot jar，仅 API）─────────────┐
 │  Filter 链: TraceId → Session/认证 → TenantContext → CSRF → 限流                 │
 │  Controller → Service → Mapper                                                  │
 │  横切: 租户拦截器 | 数据权限拦截器 | @PreAuthorize | @AuditLog | 数据分级        │
 │        变更流水线(@ChangeAction,1.2) | 统一异常                                │
 └──────────────────────────────┬───────────────────────────┬─────────────────────┘
                                ▼                           ▼
                          MySQL 8.4                    Redis 7
```

交付形态:

- **官方发行版**(前后端分离,两份产物):后端 `java -jar shi-server.jar` 只提供 API;前端 `web/dist` 由 Nginx 托管,`/api` 反代到后端。或 `docker compose up`(web + app + MySQL + Redis)。首次启动自动执行 Flyway 迁移并初始化平台管理员。
- **必须同源部署**:会话 Cookie 为 `SameSite=Lax` 且后端不提供 CORS,前后端不能分属不同域名/端口直连;Nginx 反代是默认形态。
- **作为依赖使用**:使用者新建自己的 Spring Boot 项目,依赖 `shi-spring-boot-starter`,业务代码与核心物理分离(第 4.3 节)。

## 4. 仓库结构与扩展契约

### 4.1 目录结构

```
shi-saas/
├─ pom.xml                       # 父 POM:依赖版本管理、插件配置
├─ shi-common/                   # 通用:基础类、错误码、统一响应、工具类(不依赖 Spring Web)
├─ shi-framework/                # 横切能力(包内分层)+ Spring Boot 自动配置
│   └─ com.shi.saas.framework
│       ├─ security/             # 认证、会话、Principal、权限表达式 @ss
│       ├─ tenant/               # TenantContext、租户拦截器
│       ├─ datascope/            # @DataScope、数据权限拦截器
│       ├─ audit/                # @AuditLog、AuditDiff、字段级变更
│       ├─ dataclass/            # @DataClass、脱敏/加密/导出规则
│       ├─ change/               # 变更流水线(1.2 起,1.0 仅放接口与注解)
│       ├─ web/                  # 全局异常、响应包装、Jackson(Long→String)、限流
│       ├─ mybatis/              # MyBatis-Plus 配置、BaseEntity、ID 生成、逻辑删除
│       ├─ storage/              # 文件存储 SPI、本地实现(原子写、魔数校验、SHA-256)
│       ├─ flyway/               # 核心 + 扩展两套迁移的装配
│       ├─ plugin/               # 插件接入:PluginMenuContributor + 菜单幂等落库(第 16 号文档)
│       └─ redis/                # 缓存键规范、分布式锁
├─ shi-module-system/            # 系统模块:租户、用户、角色、部门、菜单、字典、参数、日志、安全体检
│                                #   核心 Flyway 迁移(db/migration)随本模块发布——M0 修正:
│                                #   迁移必须在库里而不是发行版 shi-server 里,扩展项目才能通过 starter 获得
├─ shi-spring-boot-starter/      # 聚合依赖:framework + module-system,使用者只依赖它
├─ shi-test/                     # 测试套件:租户隔离、授权矩阵、迁移、分级覆盖率(随版本发布)
├─ shi-server/                   # 官方发行版:main、application.yml,仅 API(不含前端,无迁移脚本)
├─ examples/
│   └─ shi-plugin-demo/          # 示例业务插件:普通 jar,放进 plugins/ 即生效(单进程、单启动类),CI 中持续构建
├─ web/                          # 前端 Vue 项目(见第 15 节)
├─ docs/
└─ deploy/                       # Dockerfile、docker-compose、示例 Helm
```

**依赖方向(ArchUnit 强制)**

```
shi-server / 使用者项目 → shi-spring-boot-starter → shi-module-* → shi-framework → shi-common
module 之间禁止直接依赖对方的 mapper/entity,只能通过对方公开的 api 包或 Spring 事件交互
```

### 4.2 模块内包结构与可见性

```
com.shi.saas.module.system
 ├─ api/event/      # 【公开契约】领域事件(TenantCreatedEvent 同时是 TenantInitializer 的入参),遵循 semver
 ├─ spi/            # 【公开契约】扩展点接口,遵循 semver
 ├─ controller/
 ├─ service/
 ├─ mapper/
 ├─ entity/
 ├─ dto/<域>/       # 按业务域分子包:audit auth common config dept dict file job menu role tenant user
 ├─ convert/
 ├─ policy/         # 跨服务的授权与业务规则(平台/租户/授权守卫、密码策略)
 ├─ jobs/           # 核心自带的定时任务处理器(JobHandler 实现)
 └─ securitycheck/  # 本模块贡献的安全体检项
```

约定:**只有 `api`、`spi` 包和文档标注的公开数据库表属于稳定契约**。其余包都是内部实现,随时可变,
使用者不得依赖(`ShiArchRules.MODULES_MUST_NOT_EXPOSE_INTERNALS` 强制)。

分层不变,按业务域分子包只做到 `dto` 这一层:它是唯一数量会随功能线性膨胀的包;其余各层每个域一两个类,平铺更好找。
前端 `web/src/api/types/` 按同样的域拆文件,`types/index.ts` 统一导出,页面仍从 `@/api` 导入。

演示性质的代码(如示例任务、示例业务)不进核心,做成插件放在 `examples/shi-plugin-demo`(见 16 号文档)。

### 4.3 可升级的二次开发模型

目标:使用者的定制不修改核心源码,升级核心不丢失定制。

| 层面 | 机制 |
|---|---|
| 依赖 | 使用者项目依赖 `shi-spring-boot-starter`,核心以 Maven 制品发布,不 fork |
| 后端扩展 | 实现 `spi` 中的扩展点(见下表)、监听领域事件、用 `@Bean` 覆盖带 `@ConditionalOnMissingBean` 的默认实现 |
| 数据库扩展 | 独立的扩展迁移:`db/migration-ext` + `flyway_schema_history_ext`(第 4.4 节) |
| 前端扩展 | 前端是一个标准 Vue 项目,使用者直接在自己的项目里加页面(见第 15 节说明) |
| 兼容保障 | `api`/`spi`/`framework.plugin` 受 japicmp 检查;`examples/shi-plugin-demo` 在 CI 中随核心一起构建与运行测试;破坏性变更只能在主版本 |

**1.0 提供的扩展点(SPI)**

| 扩展点 | 用途 |
|---|---|
| `LoginAuthenticator` | 增加登录方式(验证码、企业微信、自有 SSO 等) |
| `DataScopeProvider` | 自定义数据范围规则 |
| `TenantInitializer` | 租户开通时初始化业务数据 |
| `AuditEnricher` | 给审计日志补充业务上下文 |
| `PermissionContributor` | 在运行时补充权限点集合 |
| `SecurityCheckContributor` | 向「安全体检」增加检查项 |
| `PluginMenuContributor` | 插件声明自己的菜单与权限点,由核心幂等落库(见 16 号文档) |

### 4.4 核心迁移与扩展迁移

- 核心:`classpath:db/migration`,历史表 `flyway_schema_history`,由核心版本控制。
- 扩展:`classpath:db/migration-ext`,历史表 `flyway_schema_history_ext`,由使用者控制,版本号自由。
- 执行顺序:**先核心后扩展**。扩展脚本不得修改 `sys_` 前缀的表(CI 静态检查);扩展表通过 `tenant_id`、`user_id` 等逻辑关联核心表。
- 核心承诺的**公开表契约**:`sys_user`(`id`、`tenant_id`、`dept_id`、`username`、`nickname`、`status`)、`sys_dept`(`id`、`tenant_id`、`parent_id`、`ancestors`、`name`)、`sys_role`(`id`、`tenant_id`、`code`)、`sys_tenant`(`id`、`code`、`name`)。这些列不会在次版本中删除或改变含义。

### 4.5 对象模型与转换

#### 对象分层

| 对象 | 命名 | 位置 | 用途 |
|---|---|---|---|
| 入参 | `XxxCreateReq`、`XxxUpdateReq`、`XxxPageReq` | `dto/` | Controller 入参,带 Jakarta Validation 校验注解 |
| 出参(VO) | `XxxResp` | `dto/` | Controller 出参,字段按数据分级输出(第 9 节) |
| 实体 | `Xxx`(与表一一对应) | `entity/` | 仅在 Service 与 Mapper 之间流动 |
| BO | `XxxBO` | `bo/` | **默认不建**。仅当业务对象需要聚合多个实体或承载领域规则时才引入 |

默认链路:`Req → Entity → Mapper`,`Entity → Resp`。不为了形式多加一层 BO,避免无意义的对象搬运;`Req`/`Resp` 优先使用 Java `record`(不可变)。**Controller 不得接收或返回 Entity**(防止批量赋值与内部字段泄漏),由 ArchUnit 强制。

#### 转换库:MapStruct

| 方案 | 机制 | 性能 | 类型安全 | 结论 |
|---|---|---|---|---|
| **MapStruct** | 编译期生成普通 Java 代码 | 与手写 getter/setter 等同,无反射 | 字段缺失、类型不匹配在**编译期**报错 | **采用** |
| Spring `BeanUtils.copyProperties` | 运行时反射 | 较慢 | 漏字段、类型不符静默忽略 | 禁止用于业务对象转换 |
| Dozer / ModelMapper | 运行时反射 + 配置 | 明显慢于手写 | 运行时才暴露错误 | 不采用 |
| Orika | 运行时生成字节码 | 较快 | 运行时错误,维护活跃度较低 | 不采用 |

采用它的另一个原因是**安全**:转换代码是显式生成的,生成物可读、可调试、可评审,字段怎么映射一目了然。

#### 统一配置与写法

```java
@MapperConfig(
    componentModel = MappingConstants.ComponentModel.SPRING,
    unmappedTargetPolicy = ReportingPolicy.ERROR,      // 目标字段漏映射 → 编译失败
    unmappedSourcePolicy = ReportingPolicy.IGNORE,
    nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE) // 更新时 null 不覆盖
public interface ShiMapperConfig {}

@Mapper(config = ShiMapperConfig.class)
public interface UserConvert {

    UserResp toResp(User entity);
    List<UserResp> toRespList(List<User> list);

    // 入站映射必须显式忽略内部字段,防止批量赋值(mass assignment)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "tenantId", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "password", ignore = true)       // 密码走专门流程加密
    User toEntity(UserCreateReq req);

    // 更新:只覆盖 Req 中出现的字段
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "tenantId", ignore = true)
    @Mapping(target = "password", ignore = true)
    void update(UserUpdateReq req, @MappingTarget User entity);
}
```

规则:

1. **入站(Req → Entity)必须显式忽略** `id`、`tenantId`、`deleted`、`version`、`createdBy` 等内部字段。`unmappedTargetPolicy = ERROR` 保证新增实体字段时必须有人决定如何映射,不会悄悄被客户端写入。重复的忽略声明可封装为组合注解(MapStruct 1.5+ 支持,M0 验证)。
2. **转换器保持纯函数**:不查库、不调用 Service。需要额外数据(如部门名称)在 Service 里查好后用 `@Context` 或二次赋值。
3. **脱敏不在转换器里做**:数据分级由 Jackson 序列化阶段统一处理,转换器只搬运数据,避免脱敏逻辑分散。
4. 分页:提供 `PageResp<T>` 与 `PageConvert.of(IPage<E>, Function<E,T>)` 通用转换,不为每个模块重复写。
5. **Lombok 与 MapStruct 共存**:`annotationProcessorPaths` 顺序为 `lombok` → `lombok-mapstruct-binding` → `mapstruct-processor`,否则会出现字段缺失的编译错误。
6. 命名:每个模块的转换器放 `convert/`,命名 `XxxConvert`;一个实体对应一个转换器。

## 5. 多租户设计

**模式**:共享库、共享 Schema,业务表带 `tenant_id`。选它是因为运维最简单,代价是隔离全靠应用层与测试保证(MySQL 没有行级安全 RLS)。

### 5.1 租户标识来源

- 登录页输入 **租户编码 + 用户名 + 密码**(也可通过租户绑定域名自动识别)。
- 登录成功后,`tenantId` 写入会话 Principal。此后**一律从 Principal 取**,不信任请求头、参数、请求体里的任何租户字段。
- 未登录接口(登录、验证码)只允许通过租户编码解析租户,且必须校验租户状态与有效期。

### 5.2 隔离机制

| 环节 | 做法 |
|---|---|
| SQL | MyBatis-Plus `TenantLineInnerInterceptor` 自动给 SELECT/UPDATE/DELETE 追加 `tenant_id = ?`,INSERT 自动填充 |
| 忽略清单 | 全局表(见文档 02 的表清单)加入 `ignoreTable`,其余**默认受租户隔离** |
| 无上下文 | 访问租户表而 `TenantContext` 为空时**直接抛异常**(fail closed),不放行 |
| 缓存 | Redis 键统一前缀 `shi:{tenantId}:...`,封装工具类,禁止手写键 |
| 文件 | 存储路径 `/{tenantId}/...` |
| 唯一约束 | 凡租户内唯一的字段,唯一索引一律包含 `tenant_id` |
| 异步/定时 | `TaskDecorator` 传递租户上下文;定时任务统一经 `JobRunner` 执行(分布式锁 + 异常隔离),访问租户表时用 `JobRunner.runForTenants` 显式指定租户(见 5.2.1) |
| 日志 | `tenantId`、`userId`、`traceId` 写入 MDC |

#### 5.2.1 定时任务

选型:Spring `TaskScheduler` 负责触发 + ShedLock(Redis)负责多实例互斥,不引入 Quartz / XXL-JOB 等独立调度系统。任务定义保存在数据库(`sys_job`),平台管理员在「系统管理 > 定时任务」里维护;调度与执行的核心在 `shi-framework`,不依赖具体的表;扩展项目不使用系统模块时,实现自己的 `JobStore` 即可复用。业务代码只依赖 `JobHandler` / `JobRunner`,将来换调度实现不影响任务本身。

**三层结构**

| 层 | 位置 | 职责 |
|---|---|---|
| `JobRunner` | shi-framework | 按任务名加分布式锁执行;异常只记日志不外溢;`runForTenants` 逐租户设置租户上下文 |
| `JobHandler` / `JobHandlerRegistry` | shi-framework | 任务的"代码"。实现接口并声明为 Bean 即自动注册,名称重复启动失败 |
| `JobScheduler` / `JobExecutor` | shi-framework | 把 `JobStore` 里启用的任务注册到调度线程池并定期同步;加锁、调用处理器、记录结果。与存储无关 |
| `JobStore`(接口) | shi-framework | 任务的存储 SPI:读取任务、记录执行开始与结束。没有实现时调度器不工作(同 `AuditSink` 的分工) |
| `MybatisJobStore`、`JobService`、`JobController`、实体与迁移 | shi-module-system | `JobStore` 的数据库实现(`sys_job` / `sys_job_log`);任务的增删改查、启停、手动执行与管理接口 |

**安全约定:任务只能按名字引用已注册的处理器。** 界面和数据库里没有"类名 + 方法名"这类字段,管理员只能选择、不能指定任意代码执行——否则任务管理就成了远程代码执行入口。处理器创建任务后不可更换。

**接入新任务**

```java
@Component
public class ExportCleanupHandler implements JobHandler {
    public String name() { return "export.cleanup"; }           // 全局唯一,建议 模块.动作
    public String description() { return "清理过期的导出文件"; }  // 界面下拉框里显示
    public void validateParams(String params) { /* 保存时校验,不合法抛 IllegalArgumentException */ }
    public void execute(JobContext ctx) { /* ctx.params() 是界面填写的参数 */ }
}
```

然后在界面新增任务选择该处理器、填 cron 即可。要出厂即带任务,在迁移脚本里往 `sys_job` 插一行(`builtin = 1` 的任务不可删除)。处理器运行在调度线程里,**没有租户上下文**:访问租户表须自己用 `TenantContext.runAs(tenantId, ...)`。

**运行机制**

- **多实例**:每个节点都注册全部启用的任务;触发时按 `job:{任务ID}` 加锁,同一时刻全集群只有一个节点执行,拿不到锁的节点静默跳过(不写日志)。
- **配置生效**:每 30 秒(`shi.job.scheduler.sync-interval`)对照库里的任务重新同步,新增、改 cron/参数、停用、删除最迟一个周期内在所有节点生效;本节点上的修改立即同步。
- **锁时长**:`lock_at_most_seconds`(10–3600,默认 300)是节点宕机时锁的兜底释放时间,须大于任务最长正常耗时,正常结束立即释放。定时触发另有 5 秒的最短持有时间,吸收节点间时钟偏差(否则"慢"的节点会在任务跑完后把同一个 cron 时刻再触发一次),因此同一个任务最短每 5 秒执行一次。手动执行没有该下限。
- **cron**:6 位(秒 分 时 日 月 周),按 `shi.job.timezone` 解释,默认 `UTC`,与全项目的 UTC 约定一致;界面会显示当前时区。
- **手动执行**:异步执行,即使任务已停用也可以;任务正在执行时拒绝(409)。结果在执行日志里看。
- **异常隔离**:处理器异常(含 Redis 不可用)记为本次失败,不终止调度,下次照常触发。
- **幂等**:仍应让任务本身尽量幂等(锁失效、手动与定时重叠等边界情况)。

**数据与日志**

- `sys_job`、`sys_job_log` 是**全局表**(已加入租户隔离的忽略清单),任务由平台统一管理,租户管理员看不到。权限点以 `system:job:` 开头,属于平台专属功能,任何租户套餐都不能包含(`PlatformGuard`)。
- 执行日志记录:触发方式(定时/手动)、结果(运行中/成功/失败)、耗时、执行节点、失败原因、手动触发人。`sys_job` 上冗余最近一次执行的时间、结果、耗时,用于列表展示。
- 管理操作(新增、修改、启停、删除、立即执行)走审计;定时触发本身不进审计,只记执行日志。
- 内置任务(`builtin = 1`)可修改 cron、参数、启停,不可删除:
  - `tenant.expiry-sweep` 租户到期扫描,每分钟一次(见文档 09 第 6.1 节);
  - `job.log-cleanup` 任务日志清理,每天 03:30,参数为保留天数(默认 30);同时把停在"运行中"超过 1 小时的残留记录结束(执行节点宕机时没有机会写结束状态)。

**配置项**

| 配置 | 默认 | 说明 |
|---|---|---|
| `shi.job.scheduler.enabled` | `true` | `false` 则本节点不自动调度(手动执行仍可用),测试和只读节点使用 |
| `shi.job.scheduler.sync-interval` | `PT30S` | 其他节点上的任务变更多久内生效 |
| `shi.job.timezone` | `UTC` | cron 解释所用的时区 |
| `spring.task.scheduling.pool.size` | `4` | 调度线程池大小(框架默认值) |

**不在范围内**:任务分片、跨任务依赖编排、失败自动重试、租户级任务。需要时再评估是否换用 XXL-JOB / PowerJob;`JobHandler` 接口不依赖调度实现,迁移成本只在调度层。

### 5.3 平台管理员

- 平台租户固定 `id = 1`,不特殊绕过拦截器。
- 跨租户操作通过**显式切换租户**接口完成:需要特定权限、限时有效、全程审计(`on_behalf_of` 记录)、界面显著提示。
- 平台级资源(租户、套餐、菜单目录)属于全局表,只有平台权限可管理。

### 5.4 租户套餐

套餐决定租户可用的菜单/功能集合;租户内角色授权不得超出套餐范围,授权时与套餐菜单求交集校验。配额、租户数据导出与清除见路线图(1.3)。

### 5.5 必须有的测试

`TenantIsolationIT`(由 `shi-test` 提供基类):启动两个租户,各写入数据;反射遍历容器中**所有** `BaseMapper`(**包含使用者扩展项目自己的 Mapper**),以租户 A 身份执行 `selectList`,断言结果里没有租户 B 的数据。新增表忘记加 `tenant_id` 或忘记处理忽略清单,CI 就会失败。自定义 XML SQL 另有单独用例。

## 6. 认证与身份模型

**方案:服务端会话 + httpOnly Cookie,不用 JWT 存浏览器。** 原因:可即时吊销、可踢人、无令牌泄漏面,对管理后台更合适。

| 项 | 设计 |
|---|---|
| 会话存储 | Spring Session + Redis,Cookie 名 `SHI_SESSION` |
| Cookie 属性 | `HttpOnly; Secure; SameSite=Lax`;会话固定防护(登录后换 ID) |
| CSRF | 启用,`XSRF-TOKEN` Cookie + `X-XSRF-TOKEN` 请求头(前端 axios 自动带) |
| 密码 | `DelegatingPasswordEncoder`,默认 Argon2id(或 BCrypt),支持算法升级 |
| 登录防护 | 失败计数 + 账号临时锁定 + IP/账号维度限流;验证码在失败 N 次后触发 |
| 首次登录 | 初始化管理员强制改密(`must_change_password`) |
| 并发会话 | 可配置单账号最大会话数,支持管理员强制下线 |
| 登录日志 | 成功/失败都写 `sys_login_log` |
| 后续 | MFA 与敏感操作二次验证(1.1)、API Key(1.3)、SSO/Passkey(1.5) |

**初始管理员**:SQL 里不放任何默认密码。应用启动时若平台租户下无管理员,读取环境变量 `SHI_INIT_ADMIN_USERNAME` / `SHI_INIT_ADMIN_PASSWORD` 创建;未提供则生成随机密码,只在控制台输出一次,且强制首次改密。

### 6.1 Principal(委托身份模型,1.0 预留)

所有操作都带有「是谁、代表谁」的信息,为视角预览、跨租户切换、AI 代理等场景预留:

```java
record ShiPrincipal(
    long tenantId,
    ActorType actorType,      // USER | SYSTEM | AGENT(预留)
    long actorId,             // 实际执行者
    Long onBehalfOf,          // 被代表的用户;视角预览/委托执行时有值
    Long delegationId,        // 委托凭证ID(预留),凭证内含范围、时效、可执行动作
    Set<String> permissions,
    Set<DataScope> dataScopes
) {}
```

- 1.0 只使用 `USER` 与 `SYSTEM`;审计表已有 `actor_type`、`on_behalf_of` 列。
- 规则:`onBehalfOf` 非空时,权限取 **两者交集**(委托不得超过被代表者,也不得超过执行者)。
- `AGENT` 类型与委托凭证在后续版本启用,届时审计、审批、权限诊断无需改动数据模型。

## 7. 授权与数据权限

### 7.1 功能权限(RBAC)

- 权限标识:`模块:资源:动作`,如 `system:user:create`。
- 菜单表同时承载目录、菜单、按钮三类节点,按钮节点的 `permission` 即权限点。
- 后端:`@PreAuthorize("@ss.has('system:user:create')")`,`@ss` 是自定义权限表达式 Bean,权限集合在登录时加载进会话(角色变更时失效重载)。
- 前端:`v-permission` 指令与路由守卫只做体验优化,**后端校验是唯一的安全边界**。

### 7.2 数据权限

角色上配置数据范围:

| 值 | 范围 |
|---|---|
| 1 | 租户内全部 |
| 2 | 本部门及子部门 |
| 3 | 仅本部门 |
| 4 | 仅本人 |
| 5 | 自定义部门(`sys_role_dept`) |

- 在 Mapper 方法或 Service 方法上标注 `@DataScope(deptColumn = "dept_id", userColumn = "created_by")`,由 MyBatis-Plus `DataPermissionInterceptor` 拼接条件。
- 用户有多个角色时取并集。子部门查询依靠 `sys_dept.ancestors` 路径,避免递归 SQL。
- 带数据权限的业务表要求有 `dept_id` 与 `created_by`(规范见文档 02)。
- 需要特殊规则时实现 `DataScopeProvider` 扩展点。

### 7.3 防越权约定

- 所有按 ID 的读写接口,必须经过租户拦截器与数据权限(防 IDOR),Controller 不得绕过 Service 直连 Mapper。
- 批量接口逐条校验或在 SQL 内带范围条件,不依赖前端传来的范围。
- 授权矩阵测试(`shi-test`):对每个接口断言「无权限用户 403、跨租户 404/403、越数据范围拿不到」。

## 8. 审计与字段级历史

### 8.1 记录内容

`@AuditLog(module = "合同", action = "修改金额", bizType = "contract", bizId = "#id")` 通过 AOP 记录:

- 执行者:租户、`actor_type`、用户、`on_behalf_of`
- 请求:IP、User-Agent、traceId、URI、请求摘要、结果码、耗时
- **字段级变更** `changes`:`[{field, label, old, new, level}]`,新增记录所有字段为新值,删除记录所有字段为旧值
- 敏感度处理由数据分级决定(第 9 节),例如 `RESTRICTED` 字段只记录「已变更」,不记原值

字段变更由 `AuditDiff.of(before, after)` 生成,服务层在更新前后各取一次实体即可,框架提供模板方法避免重复代码。

### 8.2 只追加与防篡改

- 审计表和登录日志 **只追加**:数据库触发器禁止 UPDATE/DELETE(文档 02)。
- 1.4 增加哈希链列,支持篡改检测与校验接口。
- 审计写入失败不阻断业务但必须告警;关键操作(授权变更、跨租户切换、视角预览)配置为同步强一致写入。

### 8.3 产品化:详情页「变更历史」

任何实体详情页只需放置公共组件 `<AuditHistoryDrawer biz-type="contract" :biz-id="id" />`,即可展示:谁、何时、把哪个字段从什么改成什么,支持版本对比。后端提供通用接口 `GET /api/v1/audit/history?bizType=&bizId=`,权限 `audit:history:view`,并受租户与数据权限约束。

## 9. 数据分级

**一次声明,处处生效。** 在实体/DTO 字段上声明分级,框架在所有出口统一处理,而不是各处手写脱敏。

```java
public class Customer {
    @DataClass(Level.INTERNAL)                    private String name;
    @DataClass(value = Level.CONFIDENTIAL, mask = Mask.PARTIAL) private String email;
    @DataClass(value = Level.RESTRICTED,  mask = Mask.MOBILE)   private String mobile;
    @DataClass(value = Level.RESTRICTED,  encrypted = true)     private String idCardNo;
}
```

### 9.1 级别与行为

| 级别 | 典型字段 | 接口返回 | 导出 | 审计 | 落库 | 日志 | AI/自动化读取 |
|---|---|---|---|---|---|---|---|
| `PUBLIC` | 名称、编码 | 明文 | 允许 | 记录原值 | 明文 | 允许 | 允许 |
| `INTERNAL`(默认) | 备注、状态 | 明文 | 允许 | 记录原值 | 明文 | 允许 | 允许 |
| `CONFIDENTIAL` | 邮箱、金额 | 按权限,默认部分脱敏 | 需 `data:export:confidential` | 记录脱敏值 | 明文 | 脱敏 | 需授权 |
| `RESTRICTED` | 手机号、证件号、密钥 | 默认脱敏,需 `data:unmask` 且每次**审计** | 默认禁止,租户可配置审批后导出 | **只记「已变更」** | 可选应用层加密 | **禁止** | **禁止** |

### 9.2 实现

- **输出**:Jackson `BeanSerializerModifier` 读取注解,按当前 Principal 权限决定明文或脱敏;「查看明文」是一次显式调用,写审计。
- **落库**:`EncryptedTypeHandler`(AES-GCM,密钥来自环境变量/密钥服务,密文带 `keyId` 前缀以支持轮换)。加密字段不能直接参与模糊查询,需要精确查询时用盲索引(后续版本)。
- **审计**:`AuditDiff` 读取同一注解。
- **导出/AI**:导出引擎与 MCP 适配层统一过滤。
- **覆盖率测试**:`shi-test` 的 ArchUnit 规则检查实体中名称含 `password`、`mobile`、`idcard`、`secret` 等的字段必须声明分级,漏标则 CI 失败。
- 1.0 范围:注解、响应脱敏、审计处理、日志处理、加密类型处理器、覆盖率测试;导出规则随导出功能在 1.3 落地。

## 10. 可信变更

目标:让关键变更可预演、可按策略审批、可追溯、可撤销,无论发起者是人、定时任务还是 AI。

### 10.1 流水线

```
发起命令 ──▶ 预演(影响范围/差异) ──▶ 匹配策略 ──┬─ 无需审批 ──▶ 执行 ──▶ 审计(字段差异) ──▶ 撤销窗口
                                              └─ 需审批 ──▶ 变更请求(待审批) ─ 通过 ─▶ 执行(同上)
                                                                         └ 拒绝/过期/撤回
```

### 10.2 在代码里长什么样

```java
@ChangeAction(code = "contract.update-amount", risk = Risk.HIGH,
              undoable = true, sideEffects = SideEffects.NONE)
@PreAuthorize("@ss.has('contract:update')")
@AuditLog(module = "合同", action = "修改金额", bizType = "contract", bizId = "#cmd.id")
public void updateAmount(UpdateAmountCmd cmd) { ... }
```

`@ChangeAction` 是对既有方法的**声明式增强**,不改变方法体。未标注的方法行为不变。

### 10.3 能力与边界

| 能力 | 说明 | 边界 |
|---|---|---|
| **预演** | 在事务内执行并回滚,返回影响条数与字段差异 | 仅 `sideEffects = NONE`(只改本库)的动作;有外部副作用的动作只返回声明的影响说明 |
| **审批策略** | 管理员配置:动作编码 + 条件表达式 + 审批人(角色/指定人/部门负责人)+ 所需通过数 + 有效期 | 条件表达式使用只读 SpEL(`SimpleEvaluationContext`,无类型引用、无方法调用白名单外),防止表达式注入 |
| **四眼原则** | 申请人不能审批自己的请求 | |
| **执行校验** | 审批通过后执行前,用 `base_version`(乐观锁)校验记录未被他人改动;已变化则请求失效并提示重新发起 | |
| **撤销** | 窗口期内(默认 24 小时)依据变更记录做反向更新;若当前值已不等于变更后的值,则提示冲突,不强行覆盖 | `RESTRICTED` 字段未记录原值,不可自动撤销;有外部副作用的动作不可撤销 |
| **二次验证** | `HIGH` 及以上动作要求最近 N 分钟内重新验证身份(密码/MFA) | 随 1.1 的 MFA |
| **留痕** | 请求、审批意见、执行结果、撤销全部写审计,并通过 `change_request_id` 关联 | |

### 10.4 版本计划

- **1.0**:`@ChangeAction`/`Risk` 等注解与接口占位,字段级审计打底。
- **1.2**:策略、变更请求、审批箱、预演、撤销、前端组件 `ChangePreviewModal` / 审批箱。数据表设计见文档 02 第 7.5 节。

## 11. 权限透明与治理

### 11.1 权限诊断(1.1)

「为什么我看不到 / 不能操作?」`GET /api/v1/system/permission/explain?userId=&permission=` 返回推理链:账号与租户状态 → 套餐是否包含 → 哪些角色授予/缺失 → 角色是否停用 → 数据范围计算结果。前端提供诊断页,管理员和运维可直接使用。

### 11.2 只读视角预览(1.1)

管理员可「以某用户视角只读查看」:建立限时会话覆盖层,`actor` 为管理员,`onBehalfOf` 为目标用户,权限取交集;**所有非 GET 请求一律拒绝**;全程同步审计,界面常驻醒目提示。

### 11.3 治理(1.4)

- 权限变更预演:修改角色前提示「将使 N 个用户新增访问 M 个权限点」(前后权限集合求差)。
- 权限健康度:长期未登录账号、全数据范围角色、异常授权。
- 定期权限复核:创建复核任务,由部门负责人逐项确认下属权限,留存结果。

## 12. 安全体检

平台管理员可打开「安全体检」页(`system:security-check:view`),系统自检当前部署,结果分为 通过 / 警告 / 失败,并给出整改建议:

- Cookie 的 `Secure/HttpOnly/SameSite` 属性、CSRF 是否开启、HTTPS 是否生效
- 是否仍存在未改密的初始管理员、密码策略强度、会话超时
- 迁移账号与运行账号是否分离、Flyway 是否有待执行迁移
- 加密密钥是否已配置、Actuator 端点暴露范围、CORS 是否为通配
- 响应头(CSP、HSTS 等)是否存在
- 使用者通过 `SecurityCheckContributor` 追加自己的检查项

## 13. API 规范

- 路径:`/api/v1/{module}/{resource}`,REST 风格;动作类接口用 `POST /{id}/{verb}`。
- 响应:`{ "code": 0, "message": "ok", "data": ..., "traceId": "..." }`;错误码分段(通用 / 认证 / 租户 / 业务)。
- **Long 型 ID 一律序列化为字符串**(雪花 ID 超出 JS 安全整数范围),Jackson 全局配置。
- 校验:Jakarta Validation,分组校验;统一异常处理返回字段级错误。
- 对象:Controller 入参/出参只用 `Req`/`Resp`,不直接暴露 Entity;转换统一使用 MapStruct(第 4.5 节)。
- 分页:`pageNo` / `pageSize`(上限 200),排序字段白名单,防止注入。
- 幂等:创建类接口支持 `Idempotency-Key`(Redis 去重)。
- 时间:数据库存 UTC,接口返回 ISO-8601(带 `Z`),前端按用户时区展示。
- 契约:springdoc 生成 OpenAPI → 前端 `src/api` 自动生成 TypeScript 类型与调用函数,CI 校验生成物无差异。

## 14. 安全基线与威胁模型

### 14.1 基线清单(对照 OWASP ASVS L2)

- 会话:httpOnly + Secure + SameSite,CSRF 开启,登录后会话轮换
- 响应头:CSP、`X-Content-Type-Options`、`Referrer-Policy`、`Permissions-Policy`、HSTS(由网关或应用设置)
- 输入:统一校验;SQL 全部参数化(MyBatis `#{}`;`${}` 仅允许白名单且代码评审必查)
- 输出:前端默认转义,禁用 `v-html`(ESLint 规则拦截)
- 表达式:策略条件仅使用只读 SpEL 求值上下文
- 文件上传:类型与大小白名单、重命名、隔离存储、不执行
- 外联(Webhook 等):禁止访问内网地址(防 SSRF)
- 密钥:不入库、不入仓库,环境变量或密钥管理服务;敏感字段应用层加密
- 依赖:CycloneDX SBOM、依赖漏洞扫描、CodeQL/Semgrep
- 发布:镜像与 jar 签名(cosign),可复现构建(目标)

### 14.2 威胁与控制

| 威胁 | 控制 |
|---|---|
| 租户间数据泄漏 | 租户拦截器 fail closed、唯一索引含 tenant_id、`TenantIsolationIT`(含扩展项目) |
| 水平越权(IDOR) | 租户 + 数据权限拦截器、授权矩阵测试 |
| 垂直越权 | `@PreAuthorize` 默认拒绝;新接口无注解则 CI 报警 |
| 撞库/暴力破解 | 限流、锁定、验证码、MFA(1.1) |
| XSS 窃取会话 | httpOnly Cookie、CSP、禁用 `v-html` |
| CSRF | CSRF Token + SameSite |
| 敏感数据泄漏(导出、日志、AI) | 数据分级统一出口处理、日志禁止 RESTRICTED、分级覆盖率测试 |
| 审计被篡改 | 触发器只追加、哈希链(1.4)、独立只读账号 |
| 平台管理员滥权 | 切换租户需权限、限时、强审计;高风险变更走审批 |
| 越权的自动化/AI 操作 | 委托身份权限取交集、高风险动作转人工审批、RESTRICTED 字段禁止读取 |
| 供应链投毒 | 依赖锁定、扫描、SBOM、签名 |
| 迁移账号被滥用 | 运行时账号仅 DML,迁移账号仅发布流水线持有 |
| 扩展代码破坏核心表 | 扩展迁移 CI 静态检查,禁止改动 `sys_` 表 |

## 15. 前端设计

### 15.1 工程结构

```
web/                              # 一个标准的 Vue 项目(npm),不分 workspace
├─ package.json  vite.config.ts  tsconfig.json  index.html
└─ src/
    ├─ main.ts  app.ts  App.vue
    ├─ api/                       # 请求封装(CSRF、错误映射)、类型;之后由 OpenAPI 生成类型
    ├─ components/                # 公共组件:ProTable、AuditHistoryDrawer、MaskedText 等(按需增加)
    ├─ directives/                # v-permission
    ├─ layouts/                   # 侧栏 + 顶栏
    ├─ router/                    # 路由与登录/权限守卫
    ├─ stores/                    # Pinia:auth、app
    ├─ utils/
    └─ views/                     # 页面(业务页按 system/xxx/index.vue 分层,路径 = 菜单的 component)
```

> 早期设计把前端拆成 `apps/admin` + `packages/admin-core`(库)+ `packages/api-client` 三个 pnpm 工作区包,通过 `createAdminApp()` 注入页面。对单个应用来说层级过多,M1 已合并为上面的单项目;新增页面只要在 `views/<模块>/<页面>/index.vue` 放文件,再让平台管理员在菜单管理里新增菜单、`component` 填同一个相对路径(去掉 `.vue`)即可(见 09 号文档「动态菜单」)。后端「依赖而非 fork」的扩展模式不受影响。

### 15.2 关键设计

- **UI**:Ant Design Vue 4,按需引入;主题通过 `ConfigProvider` 的 design token 配置,支持亮/暗色与品牌色。
- **动态路由**:登录后请求 `/api/v1/auth/me` 与菜单树,生成路由与侧栏;按钮权限通过 `v-permission` 与 `usePermission()`。
- **请求层**:axios 单例,自动带 CSRF 头;统一处理 401(跳登录)、403、业务错误码、traceId 展示。
- **表格/表单**:封装 `ProTable`(查询表单 + 表格 + 分页 + 列设置)与 `ProForm`,减少重复代码。
- **可信变更组件**:`AuditHistoryDrawer`(1.0)、`MaskedText`(数据分级,点击查看明文并审计,1.0)、`ChangePreviewModal` 与审批箱(1.2)。
- **体验增强(1.4)**:命令面板(Ctrl/Cmd+K)、保存视图、行内编辑、大表虚拟滚动。
- **质量**:ESLint + Prettier + `vue-tsc`、Vitest 单测、Playwright 端到端冒烟(登录、增删改查、越权提示)。
- **开发联调**:Vite 代理 `/api` 到 `localhost:18099`;生产环境前端独立构建为 `dist`,由 Nginx 托管并对 `/api` 同源反代(前后端分离,不打进 jar)。

## 16. 可观测与运维

- Actuator:`/actuator/health`(存活/就绪探针)、`/metrics`、`/prometheus`,生产仅内网暴露。
- 日志:SLF4J + Logback(Spring Boot 默认,不额外引入依赖),配置在 `shi-server` 的 `logback-spring.xml`。统一字段 `traceId`、`tenantId`、`userId`(MDC;定时任务无请求时由 `JobRunner` 生成 `job-…` 形式的 traceId)。
  - 格式 `shi.log.format`(环境变量 `SHI_LOG_FORMAT`):`text`(默认,便于开发阅读)或 `json`(Spring Boot 内置 logstash 格式,一行一条,MDC 自动成字段,生产/容器建议使用);取值写错时应用启动失败。
  - 输出:控制台 + 文件 `logs/shi-saas.log`(全部)与 `logs/shi-saas-error.log`(仅 ERROR);按天和大小滚动,gz 压缩,默认单文件 100MB、保留 30 天、目录总量上限 5GB;文件走异步队列,队列满时丢弃新日志而不阻塞业务线程。目录、保留天数等见 `shi.log.*`。
  - 级别:全局 `SHI_LOG_LEVEL`(默认 INFO),本项目代码 `SHI_LOG_LEVEL_APP`(默认 INFO,dev 配置为 DEBUG);任意包或类可用 `logging.level.<包名>` 或环境变量 `LOGGING_LEVEL_<包名大写下划线>` 单独设置,取值 TRACE/DEBUG/INFO/WARN/ERROR/OFF,写错启动失败。测试日志写入 `target/test-logs`。扩展项目需要同样的输出时,复制 `logback-spring.xml` 与 `logback-shi-*.xml` 即可。
- 追踪:OpenTelemetry Java Agent 或 Micrometer Tracing,默认关闭,配置开启。
- 配置:`application.yml` + 环境变量覆盖,敏感项只读环境变量。
- 部署:后端 Docker 多阶段构建、非 root 运行、只读文件系统(目标);前端 `dist` 由 Nginx 托管并对 `/api` 同源反代;compose 提供 web + app + MySQL + Redis 四个服务,Helm 后续补充。
- 备份:文档给出 MySQL 备份与恢复建议;发布前必备份(见文档 02 回滚策略)。

## 17. 测试策略

| 类型 | 工具 | 重点 |
|---|---|---|
| 单元测试 | JUnit 5、Mockito | 领域规则、工具类 |
| 集成测试 | SpringBootTest + Testcontainers(MySQL/Redis) | Mapper SQL、事务、Flyway |
| 租户隔离 | `shi-test`:`TenantIsolationIT` | 所有 Mapper(含扩展项目)不串租户 |
| 授权矩阵 | `shi-test` + MockMvc 参数化 | 每个接口 401/403/跨租户 |
| 数据分级 | `shi-test`:ArchUnit 规则 | 敏感字段必须声明分级;RESTRICTED 不进日志/审计原值 |
| 迁移测试 | Testcontainers | 空库迁移到最新;上一正式版本升级到最新(含数据);扩展迁移不触碰 `sys_` 表 |
| 兼容性测试 | japicmp + `examples/shi-plugin-demo` | `api`/`spi` 二进制兼容;示例插件随核心构建通过 |
| 架构测试 | ArchUnit | 模块依赖方向、`${}` 使用、Controller 不直连 Mapper、Controller 签名不含 Entity、禁用 `BeanUtils.copyProperties` |
| 前端 | Vitest、Playwright | 组件、关键流程冒烟 |
| 安全扫描 | CodeQL/Semgrep、依赖扫描 | 每次 PR |

`shi-test` 随核心版本发布,使用者在自己的 CI 中引入,即可获得同等强度的租户隔离、授权矩阵和分级覆盖率检查。

## 18. 路线图

| 版本 | 阶段 | 内容 |
|---|---|---|
| — | **M0 骨架** | Maven 多模块、pnpm 工作区、CI、Docker Compose、Flyway 空迁移、`shi-plugin-demo` 空示例 |
| **1.0.0** | **M1 基础底座** | 租户与套餐、登录与会话、用户/角色/部门/菜单/字典/参数、数据权限、审计与字段级历史、数据分级、安全体检、`shi-spring-boot-starter`、`shi-test`、扩展迁移、官方前端 |
| **1.1.0** | M2 账号安全与权限透明 | 密码策略与历史、TOTP、会话管理、敏感操作二次验证、权限诊断、只读视角预览 |
| **1.2.0** | M3 可信变更 | 变更策略、变更请求、审批箱、预演、撤销 |
| **1.3.0** | M4 通用能力 | 文件、通知、导入导出与下载中心、API Key、Webhook(Outbox)、租户配额、租户数据导出与清除(定时任务已提前在 1.0.0 完成,见 5.2.1) |
| **1.4.0** | M5 治理与体验 | 权限变更预演、权限健康度、定期权限复核、审计哈希链与保留策略、命令面板、保存视图 |
| **1.5.0** | M6 企业集成 | OIDC/SAML SSO、Passkey、租户级身份源 |
| **2.x** | 方向储备 | AI/MCP 委托执行(沿用 Principal 与变更流水线)、配置即代码与环境晋级、租户自定义字段、请求时间线 |

范围纪律:每个版本只承诺本表所列;排期紧张时优先保证 1.0 的三根支柱(可升级、可验证、字段级历史与分级),其余顺延。

## 19. 决策记录(ADR 摘要)

| 编号 | 决策 | 理由 | 代价 |
|---|---|---|---|
| ADR-1 | 模块化单体 | 运维简单,边界靠包与 ArchUnit | 独立伸缩需后续拆分 |
| ADR-2 | 共享 Schema 多租户 | 成本低,迁移一次完成 | 无 RLS,依赖应用层与测试 |
| ADR-3 | 服务端会话而非 JWT | 可吊销、无浏览器端令牌 | 依赖 Redis |
| ADR-4 | MyBatis-Plus | 租户/数据权限拦截器成熟,Java 开发者熟悉 | 复杂 SQL 需手写 XML 并加测试 |
| ADR-5 | 不设物理外键 | 降低迁移与大表变更成本 | 完整性靠应用与测试 |
| ADR-6 | 凭证不进 SQL | 避免默认密码 | 首次启动需初始化步骤 |
| ADR-7 | Flyway 前进式迁移 | 可审计,简单 | 回滚靠新迁移与备份 |
| ADR-8 | 核心作为依赖发布,扩展项目独立,不 fork | 升级可行,是核心差异化 | 需维护 api/spi 稳定性与兼容检查,发布成本更高 |
| ADR-9 | 扩展迁移使用独立历史表 | 核心与扩展版本互不干扰 | 需自定义 Flyway 装配(待验证) |
| ADR-10 | 审计存字段级 `changes`,不存整行前后快照 | 与数据分级一致,支撑历史与撤销,体积小 | 复杂对象需实现字段映射 |
| ADR-11 | 数据分级用字段注解,统一出口处理 | 避免到处手写脱敏 | 要求所有出口走统一通道,需覆盖率测试保障 |
| ADR-12 | 可信变更用注解 + AOP,不引入 BPMN 引擎 | 轻量,贴合 Java 开发习惯 | 只适合「单步/少步审批」,复杂流程另议 |
| ADR-13 | Principal 预留 `actorType/onBehalfOf/delegationId` | 日后接入视角预览、AI 代理无需破坏性改动 | 1.0 有暂未使用的字段 |
| ADR-14 | 审批条件用只读 SpEL | 灵活又可控 | 需严格限制求值上下文并做安全测试 |
| ADR-15 | 对象转换用 MapStruct,默认 Req/Resp ↔ Entity,不强制 BO 层 | 编译期生成、零反射、漏字段编译失败;少一层对象更精简 | 需配置注解处理器;入站映射要显式忽略内部字段 |

## 20. 待确认与风险

M0 已落地,逐项验证结果与细节见 [03-M0 落地报告](03-m0-report.md)。

| # | 事项 | 状态 | 结论 |
|---|---|---|---|
| 1 | 包名 | 已采用 | `groupId=com.shi`、根包 `com.shi.saas`(M0 按此落地;如需更换,趁早改) |
| 2 | 版本锁定 | **已完成** | 见第 2 节「M0 锁定版本」;JDK 暂为 17,装好 21 后改根 pom 的 `java.version` |
| 3 | 逻辑删除 `deleted = 本行id` | **已验证** | MyBatis-Plus 直接支持 `@TableLogic(value="0", delval="id")`,生成 `SET deleted=id`;在真实 MySQL 上验证了"删除后可重建同名数据" |
| 4 | 核心 + 扩展两套 Flyway | **已验证,有修正** | 自定义装配可行;扩展实例必须 `baselineOnMigrate=true, baselineVersion=0`(否则报"非空 schema 无历史表"),因此扩展脚本版本必须大于 0 |
| 5 | 前端以库形式发布 | **已放弃** | M0 验证过可行,但对单个应用层级过多,M1 合并为单个 Vue 项目;Ant Design Vue 整体打包约 1MB,待按需引入优化 |
| 6 | 预演的事务内回滚 | 待 1.2 | 依赖服务方法只改本库;1.2 设计时逐类动作评估,注解上强制声明 `sideEffects` |
| 7 | 审计表保留策略 | 待 1.4 | 触发器禁止删除后,过期数据如何归档(分区、轮转表)在 1.4.0 前定案 |
| 8 | SQL 在真实 MySQL 上执行 | **已验证(8.0.41)** | 9 个 1.0.0 脚本(含单语句触发器、唯一索引、种子数据)在 MySQL 8.0.41 通过;**MySQL 8.4,以及 1.1 起示例脚本里的 `ALGORITHM=INSTANT`,待验证** |
| 9 | Docker / Testcontainers 路径 | 待验证 | 本机无 Docker,Testcontainers 回退路径未实际运行;CI 使用 MySQL 与 Redis 服务容器 |
| 10 | 登录后 CSRF 令牌轮换 | **已验证,有修正** | Spring Security 的 `CsrfAuthenticationStrategy` 只清旧 Cookie、新令牌延迟生成,导致登录后首个写请求被拒;改为登录/改密后显式生成并写出新令牌(`SessionLoginSupport`) |
| 11 | 权限变更后即时生效 | 待办 | 当前为登录时快照;计划"权限版本号"机制(Redis 版本 + 请求时比对 + 自动重载),随角色/套餐管理页面落地 |
| 12 | 登录验证码 | 待办 | 当前由账号锁定 + IP/账号双维度限流覆盖;验证码与 MFA 一并设计(1.1) |
| 13 | 默认密码算法 Argon2id | 待办 | 当前为 `DelegatingPasswordEncoder` 默认 bcrypt(策略限制 72 字节);引入 BouncyCastle 后切换,旧哈希登录时自动升级 |
| 14 | 会话序列化 | 待评估 | `ShiPrincipal` 以 JDK 序列化存入 Redis,要求 Redis 启用认证并限制网络;评估改为 JSON |
| 15 | Redis 7 | 待验证 | 验证用 5.0.9;CI 使用 7 |
