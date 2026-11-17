# 16 插件开发与投放

目标:业务功能以**插件 jar** 的形式插进底座,一个进程、一个启动类、一套表;插件自己构建、自己投放、
拿走即下线,全程不改核心源码,也不重打主包。

与 15 号文档的分工:15 号讲"用什么姿势扩展核心"(SPI、事件、Bean 覆盖),本篇讲"怎么把一整套业务
做成一个可投放的插件"。

## 0. 一张图看懂插件的生命周期

```mermaid
flowchart TD
    A["插件工程<br/>packaging=jar · 依赖 starter 用 provided"] --> B{"怎么进 classpath"}
    B -->|"投放式(推荐)"| C["拷进 shi-server/plugins/<br/>java -Dloader.path=plugins"]
    B -->|"编译期依赖"| D["作为宿主 pom 的 dependency<br/>打进 BOOT-INF/lib"]
    C --> E["Spring Boot 发现<br/>META-INF/spring/...AutoConfiguration.imports"]
    D --> E
    E --> F["插件自动配置<br/>@ComponentScan + @MapperScan"]
    F --> G["扩展迁移<br/>db/migration-ext → flyway_schema_history_ext"]
    F --> H["菜单声明落库<br/>PluginMenuContributor → sys_menu.plugin_id"]
    G --> I["启动完成"]
    H --> I
    I --> J{"运行态判定<br/>PluginRegistry"}
    J -->|"installed 且 enabled"| K["菜单可见 · 权限生效 · 接口可用"]
    J -->|"配置停用 disabled-plugins"| L["菜单隐藏 · 权限减除<br/>接口 404 / 4404『已被管理员停用』"]
    J -->|"jar 已移除(未安装)"| M["菜单隐藏 · 权限减除<br/>接口 404 / 4404『未安装或已下线』"]
    L -->|"改回配置 + 重启"| K
    M -->|"放回 jar + 重启"| K
    L --> N["数据与授权原样保留"]
    M --> N
```

四个判定点分别落在哪里:

| 判定点 | 代码位置 | 不做会怎样 |
|---|---|---|
| 插件在不在 | `PluginRegistry.installed()`(由 `PluginMenuContributor` 反推) | 需要额外维护一份插件清单,容易和实际 jar 不一致 |
| 菜单该不该出现 | `NavMenuService.tree()` 按 `sys_menu.plugin_id` 过滤 | 卸载后侧栏一直挂着点不开的入口 |
| 权限点还算不算 | `RbacAuthorizationLoader` 减掉已关闭插件的权限 | 角色授权、权限诊断里挂着幽灵权限 |
| 接口还通不通 | `DisabledPluginFilter` + `PluginNotFoundExplainer` | 停用/卸载都只是"看不见",直接敲 URL 照样能进去 |

> 一条贯穿全文的原则:**插件决定"它是什么"(菜单、接口、迁移),运维决定"它开不开"(装/停用),
> 核心只负责每次读取时把结论算对。** 所以这里没有任何"补偿 SQL",也不改 `status`。

## 1. 三种工程形态,先选对

| 形态 | 长什么样 | 适合谁 | 部署物 |
|---|---|---|---|
| **单模块单体** | 一个模块,业务按包分 | 只有一个业务系统的团队(最常见) | 一个 jar |
| **多模块单体** | 一个 app 模块(唯一启动类)+ 若干业务 library 模块 | 业务域多、想强制边界,但仍单进程 | 一个 jar |
| **插件** | 宿主 app + 若干**独立构建**的插件 jar | 多业务线分团队开发、要按客户组合投放 | 1 个主 jar + N 个插件 jar |

三种形态**都只有一个启动类**。区别只在"业务代码什么时候进入 classpath":

- 单模块/多模块单体:`mvn package` 时进;
- 插件:部署时把 jar 放进 `plugins/`,或作为编译期依赖进(两种都支持)。

> 常见误解:插件不是"第二个应用"。插件里**没有** `@SpringBootApplication`,也没有独立端口和独立数据源。
> 它只是被宿主装配进来的一组 Bean。

## 2. 插件的最小构成

```
shi-plugin-xxx/
├── pom.xml                                  # packaging=jar,依赖 starter(provided)
└── src/main/
    ├── java/com/yourcompany/plugin/xxx/
    │   ├── XxxPluginAutoConfiguration.java  # 唯一入口,@AutoConfiguration
    │   ├── controller/                      # @RestController
    │   ├── service/                         # @Service
    │   ├── mapper/                          # @Mapper
    │   ├── entity/                          # 继承 TenantBaseEntity
    │   ├── dto/                             # Req / Resp / Query
    │   ├── convert/                         # MapStruct
    │   └── plugin/                          # 扩展点实现(菜单/初始化/审计/任务)
    └── resources/
        ├── META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
        └── db/migration-ext/V9xx.0.0.001__xxx.sql
```

参考实现:`examples/shi-plugin-demo`。

## 3. 五步做出一个插件

### 3.1 依赖:核心用 provided

```xml
<dependency>
    <groupId>com.shi</groupId>
    <artifactId>shi-spring-boot-starter</artifactId>
    <scope>provided</scope>
</dependency>
```

`provided` 的含义:编译要用,运行由宿主提供。插件 jar 里不能再带一份核心类,否则同一个类会被两个
classloader 之外的路径重复定义,表现为各种诡异的 `ClassCastException` 与 Bean 冲突。

### 3.2 入口:一个自动配置类

```java
@AutoConfiguration
@ComponentScan(basePackages = {"com.yourcompany.plugin.xxx.controller",
        "com.yourcompany.plugin.xxx.service", "com.yourcompany.plugin.xxx.convert",
        "com.yourcompany.plugin.xxx.plugin"})
@MapperScan("com.yourcompany.plugin.xxx.mapper")
public class XxxPluginAutoConfiguration {
}
```

再写一行资源文件,让 Spring Boot 发现它:

```
src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
---
com.yourcompany.plugin.xxx.XxxPluginAutoConfiguration
```

**这一行是插件的全部"注册成本"**。宿主既不用改 `@ComponentScan`,也不用改 `@MapperScan`;
多个插件的 `@MapperScan` 互不冲突(每个自动配置类生成独立的 `MapperScannerConfigurer`)。

### 3.3 表:走扩展迁移,只建自己的表

`db/migration-ext/V9xx.0.0.001__create_xxx.sql`,写在插件的 `resources` 里即可;

- 进的是 `flyway_schema_history_ext`,与核心的 `flyway_schema_history` 分开;
- 宿主必须开着 `shi.flyway.ext.enabled`(发行版 `shi-server/application.yml` 已默认 `true`)。关掉后插件表不会建,
  现象是"插件装上了,但调接口 500"——比"没装上"更难查,所以默认打开;
- 业务表必须带 `tenant_id` 并继承 `TenantBaseEntity`(租户隔离、逻辑删除、乐观锁、审计字段全自动);
- **禁止操作 `sys_` 表**:`ExtMigrationLinter` 会在启动时拒绝(见第 5 节)。

### 3.4 菜单与权限点:声明,不要写库

```java
@Component
public class XxxPluginMenus implements PluginMenuContributor {
    @Override public String pluginId() { return "xxx"; }
    @Override public List<PluginMenu> menus() {
        return List.of(
            PluginMenu.menu(9201, 9200, "订单管理", "xxx:order:list",
                    "/xxx/order", "xxx/order/index", "ExperimentOutlined", 1),
            PluginMenu.button(9202, 9201, "新增订单", "xxx:order:create", 1));
    }
}
```

核心在启动时(所有单例创建完成、Flyway 跑完、开始接请求之前)按 id 幂等 upsert 到 `sys_menu`:
落库时会把 `plugin_id` 写成该插件的标识——**这是插件卸载后菜单能自动隐藏的唯一依据**(见 §6.1),
所以插件不要自己去写 `sys_menu`,那样归属就丢了。

授权对象由 `shi.plugin.grant.*` 控制:

| 配置 | 默认 | 说明 |
|---|---|---|
| `shi.plugin.register-menus` | `true` | 关掉后插件 Bean 照常生效,菜单改由人工建 |
| `shi.plugin.grant.enabled` | `true` | 是否自动授权 |
| `shi.plugin.grant.package-id` / `tenant-id` / `role-id` | `1` / `1` / `1` | 种子数据里平台套餐、平台租户、租户管理员角色的固定 id |
| `shi.plugin.grant.extra-roles` | 空 | `租户id:角色id`,给指定业务租户的管理员直接授权 |

业务租户要看到插件菜单,推荐**在「租户套餐」里勾选**(这样套餐边界仍然生效),而不是靠 `extra-roles` 绕过。

### 3.5 让宿主能加载它

两条路,选一条:

**A. 外置目录投放(推荐,真正的"插件")**

```bash
mvn -pl examples/shi-plugin-demo -am package
cp examples/shi-plugin-demo/target/shi-plugin-demo-1.0.0.jar shi-server/plugins/
cd shi-server && java -Dloader.path=plugins -jar target/shi-server-1.0.0.jar
```

`shi-server` 的打包 layout 是 `ZIP`(PropertiesLauncher),`-Dloader.path` 会把该目录追加进 classpath。
插件 jar 是平铺的普通 jar,不是 nested jar,所以资源扫描(`classpath*:db/migration-ext/**`)与 Flyway
都能正常读到。

> **IDE / `mvn spring-boot:run` 不会走 PropertiesLauncher**,所以 `-Dloader.path` 对它们无效。
> 开发期要挂插件,二选一:用 `java -jar` 启动;或者给 run goal 加额外 classpath:
> `mvn -pl shi-server spring-boot:run -Dspring-boot.run.folders=plugins`(IDE 里则是把 `plugins` 目录加进运行配置的 classpath)。

**B. 编译期依赖**

```xml
<dependency>
    <groupId>com.yourcompany</groupId>
    <artifactId>shi-plugin-xxx</artifactId>
    <version>1.0.0</version>
</dependency>
```

打进宿主的 fat jar。适合"一套产品固定组合"的交付方式;代价是加减插件要重打主包。

## 4. id 段与版本块:多插件不打架

菜单 id 是全局表主键,迁移版本号共用一张扩展历史表,所以**必须分段**:

| 菜单 id 段 | 用途 |
|---|---|
| 1000-2099 | 核心:系统管理、审计中心 |
| 9000-9099 | 预留:平台级插件 |
| 9100-9199 | **示例插件 demo** |
| 9200-9999 | 业务插件,按需申请 |

| 迁移版本块(首段) | 用途 |
|---|---|
| 1-99 | 核心自己的扩展脚本(当前为空) |
| 901 | **示例插件 demo** |
| 902-999 | 业务插件,按需申请 |

新建插件时先申请段,再动手;复用别人的段会在多插件共存时直接报主键冲突。

## 5. 硬约束与它的理由

| 约束 | 违反的后果 | 为什么 |
|---|---|---|
| 插件里不能有 `@SpringBootApplication` | 与宿主形成两个扫描根,菜单/安全链行为不可预期 | 一个进程一个启动类 |
| 扩展迁移不得写 `sys_` 表 | 启动时报「扩展迁移违反规则」并退出 | 核心升级会与插件改动冲突,且插件绕过权限模型 |
| 不得依赖核心内部包(`controller/service/mapper/entity/dto/convert/policy`) | ArchUnit 规则失败 | 内部实现随时变,只有 `api` / `spi` / `framework.plugin` 是契约 |
| 写接口必须带 `@AuditLog` | ArchUnit 规则失败 | 变更不可追溯 |
| 业务表必须继承 `TenantBaseEntity` | `TenantSchemaLint` 失败 | 漏租户条件就是跨租户泄露 |

插件模块里直接用 `shi-test` 的规则自查(见示例的 `PluginArchitectureTest`):

```java
@AnalyzeClasses(packages = "com.yourcompany.plugin.xxx")
class PluginArchitectureTest {
    @ArchTest static final ArchRule c1 = ShiArchRules.CONTROLLERS_MUST_NOT_USE_ENTITIES;
    @ArchTest static final ArchRule c2 = ShiArchRules.WRITE_ENDPOINTS_MUST_BE_AUDITED;
}
```

## 6. 卸载插件之后会发生什么

插件下线就是删掉 jar。菜单、授权、业务数据都还在(菜单不会被自动删除,见 §3.4),所以关键在"访问到它时给什么答复":

| 请求 | 结果 |
|---|---|
| `GET /api/v1/plugin/demo/gadgets` | HTTP 404 + 业务码 **4404**,message「请求的模块已关闭:demo 未安装或已下线」 |
| 侧栏里那条菜单 | **自动消失**(见下节) |
| 插件建的业务表 | 原样保留,数据不丢;要清理由人决定 |

### 6.1 菜单为什么能自动隐藏(而不是靠人删)

关键是**给菜单记了归属**:`sys_menu.plugin_id`(V1.0.0.018)。

- 插件注册菜单时,核心顺带写上 `plugin_id`;核心自己的菜单这一列为 `NULL`。
- 启动时得到"当前装了哪些插件"({@code InstalledPlugins},由 `PluginMenuContributor` 反推,不需要额外配置)。
- **只在读取侧过滤,从不改 `status` / `visible`**:
  - 导航树 `NavMenuService` 把"归属插件不在"的目录与菜单整条剔除;
  - 权限加载 `RbacAuthorizationLoader` 把已下线插件的权限点从快照里减掉
    (`SysMenuMapper.selectPermissionsOfClosedPlugins`)。

这样得到三个好处:

| 场景 | 结果 |
|---|---|
| 卸载插件 | 下次读菜单就没有了,无需任何补偿 SQL |
| 重新装回 | 下一次读取自动恢复;授权行(角色/套餐)一直没被删,不用重新配 |
| 管理员手工停用过某条菜单 | 不会被"对账"覆盖(我们从没写过 `status`) |

为什么不选"启动时把已卸载插件的菜单 `status` 置 1":

1. 会覆盖管理员手工停用的状态,重装后恢复成什么值说不清;
2. 需要一张归属表 + 一套"装回来再改回去"的补偿逻辑,状态越多越容易错;
3. 读时过滤是幂等的:同一个库被多少实例读、读多少次,结果都一致。

代价:每次登录多一条很小的查询(按 `plugin_id` 索引),菜单总量本来就有限。

> 已知边界:已经登录的会话里,权限快照是登录时算好的——jar 被删后,该用户已缓存的权限点要等权限
> 重载或重新登录才消失。但导航是每次 `/auth/me` 现算的,所以侧栏立刻就对;点进去只会看到
> 「该模块已关闭」,不会造成误操作。

### 6.2 菜单管理页怎么呈现这些菜单

`MenuResp` 带上了 `pluginId`,所以「系统管理 › 菜单管理」里能直接看出归属:

| 行为 | 说明 |
|---|---|
| 名称后显示紫色标签「插件 demo」 | 悬停有说明:定义来自插件,重启时按插件声明重建 |
| 编辑**仍然开放** | **停用 / 显隐 / 缓存开关**是管理员的决定(`ShiPluginMenuRegistrar` 的 upsert 只更新定义字段,不碰 status/visible),不会被覆盖 |
| 编辑弹窗给出黄色提示 | 名称、路由、组件、图标、排序会在重启时按插件声明重建,改这些等于白改 |
| **不提供删除** | 插件菜单 id 在 10000 以内,按「内置菜单」对待——增删由插件决定。要让入口消失,卸载插件即可(菜单会自动隐藏,见 6.1) |

这条划分的原则:**插件决定"它是什么",管理员决定"它开不开、显不显示"。**

### 6.3 配置级停用(不删 jar)

```yaml
shi:
  plugin:
    disabled-plugins:
      - demo            # 或环境变量:SHI_PLUGIN_DISABLED=demo,crm
```

重启后:

| 层面 | 效果 |
|---|---|
| 侧栏 | 该插件的目录与菜单消失(与卸载一致) |
| 权限 | 它的权限点从用户权限快照里减掉 |
| 接口 | **过滤器在 Controller 之前**回 404 + 4404「已被管理员停用」 |
| 数据 / 授权 | 全部保留;取消停用后原样恢复,不用重新授权 |

与"卸载"的区别:

| | 卸载(删 jar) | 停用(改配置) |
|---|---|---|
| 操作 | 删 jar + 重启 | 改一行配置 + 重启 |
| 插件类 | 不在进程里 | **仍在进程里**,只是入口被拦 |
| 用户看到的提示 | 「未安装或已下线」 | 「已被管理员停用」 |
| 适合 | 这条业务线不卖了 | 灰度/临时关闭,还要留回来 |

实现:`PluginRegistry`(installed / disabled / enabled 三个集合)+ `DisabledPluginFilter`。

**为什么必须有那个过滤器**:隐藏菜单、减掉权限只是"入口看不见",直接敲 URL 仍然能打进 Controller
——插件的 Bean 还在容器里。没有这一层,停用就是假的。

**边界(必须知道)**:配置停用作用于**入口**——HTTP 接口、菜单、权限点。插件注册的**定时任务**与
**租户开通初始化**仍会执行,因为它们没有"入口"这个概念。要连任务一起停,用「定时任务管理」把对应任务停用;
要连类一起卸掉,还是删 jar。

实现:`framework.plugin.PluginNotFoundExplainer` 实现了 `framework.web.NotFoundExplainer`,
在"没有任何处理器接住请求"时被询问一次,三条判断:

1. 路径不在 `shi.plugin.api-prefix` 下 → 不解释,走通用 404;
2. 在命名空间下、但该插件**已安装** → 不解释(是接口路径写错或版本不匹配,别误报成"关闭");
3. 在命名空间下、插件**没装** → 「模块已关闭」,日志记一条 **info**(不是 ERROR,因为这不是故障)。

| 配置 | 默认 | 说明 |
|---|---|---|
| `shi.plugin.api-prefix` | `/api/v1/plugin` | 插件接口命名空间 |
| `shi.plugin.explain-closed-modules` | `true` | 是否启用「模块已关闭」答复 |

**命名空间是硬约定**:插件接口必须写在 `{shi.plugin.api-prefix}/{pluginId}/**` 下
(示例:`/api/v1/plugin/demo/gadgets`)。绕开它自建前缀,就等于放弃"这是哪个模块的请求"的识别能力,
卸载后只能退回通用 404。

前端配套:示例页面把 4404 渲染成**整页提示**而不是一个 toast
(`web/src/views/plugin-demo/gadget/index.vue`);其它页面通过 `@/api` 至少能拿到可读的 message。

## 7. 排障

| 现象 | 先看什么 |
|---|---|
| 插件接口 404 | 启动日志里有没有你的 `AutoConfiguration` 类;确认 `-Dloader.path` 指向的目录真的含 jar |
| 菜单没出现 | 日志搜「插件菜单已注册」;没有这条看 `register-menus` 是否被关、或菜单表是否还没迁移 |
| 菜单在「菜单管理」里但侧栏没有 | 当前登录的租户没有被授予该菜单:检查套餐勾选与角色菜单 |
| 接口 403 | 权限点没授给当前角色,或在 `@PreAuthorize` 里写错了串(必须与菜单 permission 一字不差) |
| 启动报「扩展迁移违反规则」 | 迁移脚本里出现了 `sys_` 表的增删改,改用 `PluginMenuContributor` 声明菜单 |
| `ClassCastException` / 两个同名类 | 插件误把核心打进来了:检查 starter 是否 `provided` |

## 8. 升级核心

插件与核心之间只有三类契约:`api`(事件/DTO)、`spi`(扩展点)、`framework.plugin`(插件接入)。
升级时只改 starter 版本号重新编译插件:

```xml
<version>1.0.0</version>   <!-- 改成新版本 -->
```

核心按 15 号文档第 9 节的契约政策保证主版本内的兼容;破坏性变更会先触发 japicmp 失败,
再在发布说明里写明迁移步骤。
