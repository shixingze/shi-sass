# 15 扩展开发指南

目标:定制不修改核心源码,升级核心不丢定制(架构文档 4.3、ADR-8)。

## 1. 两种使用方式,先选对

| 你的需求 | 做法 |
|---|---|
| 只要一套现成的多租户底座 | 直接部署官方发行版,业务做成**插件 jar**(推荐,见 16 号文档),或写成自己的 Spring Boot 项目——两者都只依赖 `shi-spring-boot-starter` |
| 要改核心的行为 | 用本文的扩展点(SPI)或覆盖带 `@ConditionalOnMissingBean` 的 Bean |
| 要改核心的源码 | **不要**。那是 fork,升级就断了 |

核心的稳定契约只有两类包:`api`(事件与对外 DTO)和 `spi`(扩展点)。
`controller` / `service` / `mapper` / `entity` / `dto` / `convert` / `policy` 都是内部实现,随时会变,不要依赖
(ArchUnit 规则 `MODULES_MUST_NOT_EXPOSE_INTERNALS` 会在 CI 里拦住这种依赖)。

## 2. 项目骨架

```xml
<dependency>
    <groupId>com.shi</groupId>
    <artifactId>shi-spring-boot-starter</artifactId>
    <version>1.0.0</version>
</dependency>
```

```java
@SpringBootApplication
@MapperScan("com.mycompany.app.mapper")   // 只扫自己的 Mapper
public class MyApplication { }
```

- 核心的 Bean(framework 与 module-system)由 starter 的自动配置装配,不需要 `@ComponentScan("com.shi.saas")`;
- 扩展迁移放 `classpath:db/migration-ext`,历史表是独立的 `flyway_schema_history_ext`,版本号自己定;
- 业务表继承 `TenantBaseEntity`,自动获得 `tenant_id` 隔离、逻辑删除、乐观锁、审计字段。

`examples/shi-plugin-demo` 是一个能跑的完整示例:普通 jar、自带自动配置与扩展迁移、带菜单声明与多个扩展点实现,
并在 CI 里随核心一起构建——它的 `DemoPluginDbTest` 断言"宿主扫不到插件包时,插件 Bean 只靠自动配置也装配成功",
以及"插件不写任何安全配置就有鉴权"。要做"整套业务以 jar 投放"的形态(插件),直接照 16 号文档走。

## 3. 扩展点速查

都是"声明为 Spring Bean 即生效",不需要注册表,也不需要配置文件。

| 扩展点 | 位置 | 什么时候执行 | 抛异常的后果 |
|---|---|---|---|
| `TenantInitializer` | `module.system.spi` | 新租户建好种子数据后,同一事务内 | **整个租户创建回滚** |
| `LoginAuthenticator` | `module.system.spi` | 账号密码校验失败之后、判定登录失败之前 | 记 warn,继续问下一个 |
| `PermissionContributor` | `module.system.spi` | 登录时、权限版本变化后重载时 | **本次权限加载失败**(不能登录/不能刷新) |
| `DataScopeProvider` | `framework.datascope` | 每次带 `@DataScope` 的查询拼条件时 | **本次查询失败**(fail closed) |
| `AuditEnricher` | `framework.audit` | 审计记录写入前 | 记 warn,审计照常写 |
| `SecurityCheckContributor` | `framework.securitycheck` | 执行安全体检时 | 该项体检失败,其他照常 |
| `PluginMenuContributor` | `framework.plugin` | 启动时(单例创建完成、迁移结束之后) | 记 warn,应用继续启动,该插件菜单不落库 |

`PermissionContributor` 只接受形如 `module:resource:action` 的标识(长度与字符都受限),非法项会被忽略并记 warn。

## 4. 逐个示例

### 4.1 开通租户时建自己的初始数据

```java
@Component
public class TenantBootstrap implements TenantInitializer {
    private final WarehouseMapper warehouseMapper;

    @Override
    public void initialize(TenantCreatedEvent tenant) {
        Warehouse main = new Warehouse();
        main.setName("默认仓库");
        main.setDeptId(tenant.rootDeptId());      // 核心已建好的根部门
        warehouseMapper.insert(main);              // tenant_id 由拦截器自动填
    }
}
```

要"失败也不影响开通"的初始化,自己 try/catch 记日志;否则异常会让整个租户创建回滚(不会留下半个租户)。

### 4.2 增加一种登录方式

```java
@Component
public class SsoLoginAuthenticator implements LoginAuthenticator {
    @Override
    public Optional<String> authenticate(LoginAttempt attempt) {
        String ticket = attempt.request().getHeader("X-Sso-Ticket");
        if (ticket == null || ticket.isBlank()) {
            return Optional.empty();              // 不是我这种登录方式
        }
        return ssoClient.verify(ticket, attempt.tenantCode())
                .map(SsoUser::localUsername);     // 映射到已存在的本地登录名
    }
}
```

注意:它只在**密码不正确或账号对不上**时被询问,所以永远不会让错误密码通过;
返回的登录名仍要过"用户存在 / 未停用 / 未锁定"三关。会话建立、权限加载、登录日志都还是核心做的。

### 4.3 自定义数据范围

内置规则只有五种:全部、本部门、本部门及下级、仅本人、自定义部门集合。遇到"按项目组""按分管领导"时:

```java
@Component
public class ProjectScopeProvider implements DataScopeProvider {
    @Override
    public String additionalCondition(DataScopeRequest request) {
        if (!"ext_contract".equals(request.table())) {
            return null;                          // 只管自己的表
        }
        // 只能拼数字与固定列名:任何来自请求参数的值都是注入面
        return request.column("project_id") + " IN (SELECT project_id FROM ext_project_member"
                + " WHERE tenant_id = " + request.tenantId()
                + " AND user_id = " + request.userId() + ")";
    }
}
```

返回值与内置条件是 **OR** 关系,语义是"扩大可见范围"。要收窄请在业务查询里加条件。

### 4.4 运行时补权限点

```java
@Component
public class PartnerPermissionContributor implements PermissionContributor {
    @Override
    public Set<String> contribute(PermissionContext ctx) {
        return partnerDirectory.readOnlyPermissionsOf(ctx.tenantId(), ctx.userId()); // 例:Set.of("contract:order:list")
    }
}
```

只返回权限标识(形如 `contract:order:list`),不要试图返回租户级别或平台级别的"通行证"。
核心会给补充项记一条 info 日志(补了几个、来自哪个实现),排查"他为什么有这个权限"时先看它。

### 4.5 给审计补业务上下文

```java
@Component
public class ContractAuditEnricher implements AuditEnricher {
    @Override
    public void enrich(AuditEnrichment target) {
        if ("contract".equals(target.bizType())) {
            target.put("contractNo", contractNoOf(target.bizId()));
            target.put("审批节点", currentNodeOf(target.bizId()));
        }
    }
}
```

补充内容写进 `sys_audit_log.context`(JSON),**不参与检索**;单条最多 20 个键,超出丢弃。
不要放敏感字段:审计表只追加、长期保留。

### 4.6 给安全体检加检查项

```java
@Component
public class MySecurityCheck implements SecurityCheckContributor {
    @Override
    public List<SecurityCheck> checks() {
        return List.of(myCheckItem);   // 体检页按顺序执行,可以正常用 Mapper(租户上下文已就绪)
    }
}
```

## 5. 领域事件

核心发布两类事件(`module.system.api.event`),都在**事务提交后**触发:

| 事件 | 携带 | 典型用途 |
|---|---|---|
| `TenantCreatedEvent` | 租户 id/编码/名称、套餐 id、初始管理员登录名、根部门 id | 发开通通知、在外部系统建租户 |
| `UserCreatedEvent` | 租户 id、用户 id、登录名、昵称、部门 | 同步通讯录、发初始密码 |

```java
@Component
public class TenantCreatedNotifier {
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(TenantCreatedEvent event) {
        mailService.sendWelcome(event.tenantId(), event.adminUsername());
    }
}
```

用 `AFTER_COMMIT` 而不是普通 `@EventListener`:普通监听器在事务提交前跑,那时读库读不到新租户;
而且监听器抛异常不会回滚已经提交的租户——这正是它和 `TenantInitializer` 的分工:
**要强一致、失败就整体回滚 → 用 Initializer;要"通知别人""外部系统"→ 用事件。**

## 6. 前端怎么扩展

前端目前**没有以库的形式发布**(M0 验证过 `packages/admin-core` 方案,对单应用层级过多,已放弃)。
现实做法有两种:

1. **在 `web/` 里加页面**(推荐,适合自己维护一套前端):新建 `src/views/<模块>/<页面>/index.vue`,
   然后让平台管理员在「系统管理 > 菜单」里新增菜单,`component` 填 `模块/页面`(不带 `.vue`),
   路由由菜单动态生成,不需要改路由表。页面属于某个插件时,菜单也不用手工建:插件用
   `PluginMenuContributor` 声明即可(见 16 号文档),示例见 `web/src/views/plugin-demo/gadget/index.vue`;
2. **以 `web/` 为模板另起一个前端**:保留登录、布局、权限指令、`src/api/client.ts`,删掉不需要的页面。
   这种方式下升级要手工比对,属于已知代价。

前端与后端**必须同源部署**(会话 Cookie 是 `SameSite=Lax`),细节见 14 号文档第 1 节。
接口基址如果需要换,构建前设 `VITE_API_BASE`(见 `web/src/env.d.ts`)。

## 7. 升级核心

1. 改依赖版本:`<version>1.0.1</version>`;
2. 编译。契约(`api` / `spi`)在主版本内不会破坏兼容,编译通过基本就完成了;
3. 读发布说明里的"迁移与配置变更"(新增环境变量、行为变更);
4. 跑自己的测试(建议引 `shi-test` 拿到租户隔离与数据分级的检查);
5. 发布前用 japicmp 对比一次(核心维护者视角):`mvn -P compat verify -Djapicmp.baseline=1.0.0`。

## 8. 反模式

| 不要 | 因为 |
|---|---|
| fork 核心改源码 | 升级即断裂,ADR-8 的取舍就白做了 |
| 直接依赖 `module.system.service.*` / `mapper.*` | 内部实现随时变;ArchUnit 会拦 |
| 扩展迁移里改 `sys_` 表 | 启动时就会被拒(`扩展迁移违反规则`),核心升级会与你的改动冲突 |
| 在 `DataScopeProvider` 里拼请求参数 | 直接是 SQL 注入面 |
| 用事件做"必须成功"的初始化 | 监听器失败不会回滚,数据会缺失;用 `TenantInitializer` |
| 把 `Idempotency-Key` 写死成常量 | 所有写请求会互相顶掉,第二个开始全 409 |
| 把敏感字段塞进 `AuditEnricher` | 审计只追加、长期保留,泄漏无法回收 |

## 9. 契约变更政策

- 主版本(1.x → 2.x)才允许破坏性改动;
- 次版本只做增量:`api` / `spi` 新增接口、新增方法(默认方法)、新增事件字段;
- 补丁版本只修 bug;
- 破坏性改动的判定以 `japicmp` 结果为准,不靠人工记忆;
- 内部包不承诺兼容,升级时出现编译错误属正常,请按本文第 1 节改用契约。
