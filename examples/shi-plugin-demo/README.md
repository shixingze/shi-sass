# shi-plugin-demo —— 示例业务插件

一个**可以独立构建、直接投放**的业务插件:构建出一个普通 jar,丢进主应用的 `plugins/` 目录重启即生效。
不需要重新打包主应用,不改核心任何一行代码,也没有第二个启动类。

它同时是 CI 里的守门测试:`DemoPluginDbTest` 用"宿主应用扫不到插件包"的方式,证明插件的 Bean 真的只靠
自己的自动配置装配成功。

## 一分钟跑通

```bash
# 1) 构建(只构建插件与它依赖的核心模块)
mvn -pl examples/shi-plugin-demo -am package

# 2) 投放:把普通 jar 拷进主应用的插件目录
cp examples/shi-plugin-demo/target/shi-plugin-demo-1.0.0.jar shi-server/plugins/

# 3) 启动主应用(注意 -Dloader.path)
cd shi-server
java -Dloader.path=plugins -jar target/shi-server-1.0.0.jar
```

启动日志里能看到:

```
插件菜单已注册:plugin=demo 菜单 5 条,新增授权 10 条
```

用平台管理员登录(`platform` / `admin`),侧栏会出现 **示例插件 › 示例业务**。

反向验证"拿走即下线":

```bash
rm shi-server/plugins/shi-plugin-demo-1.0.0.jar   # 重启后菜单与接口一起消失
```

只想**临时关掉**(不删 jar、数据和授权都保留):

```bash
java "-Dloader.path=plugins" "-Dshi.plugin.disabled-plugins=demo" -jar target/shi-server-1.0.0.jar
```

重启后侧栏不再有「示例插件」,直接访问 `/api/v1/plugin/demo/gadgets` 会得到
`404 / 4404 请求的模块已关闭:demo 已被管理员停用`;去掉那个 `-D` 参数重启就恢复。

## 一个插件包含什么

| 关注点 | 文件 | 谁负责装配 |
|---|---|---|
| 自动配置入口 | `DemoPluginAutoConfiguration` + `META-INF/spring/...AutoConfiguration.imports` | Spring Boot |
| Controller / Service / Convert | `controller/`、`service/`、`convert/` | 插件的 `@ComponentScan` |
| Mapper | `mapper/DemoGadgetMapper` | 插件的 `@MapperScan` |
| 业务表 | `db/migration-ext/V901.0.0.001__create_plugin_demo_gadget.sql` | 核心的扩展 Flyway |
| 菜单与权限点 | `plugin/DemoPluginMenus`(`PluginMenuContributor`) | 核心的 `ShiPluginMenuRegistrar` |
| 租户开通初始化 | `plugin/DemoTenantInitializer`(`TenantInitializer`) | 核心的租户创建事务 |
| 审计上下文 | `plugin/DemoAuditEnricher`(`AuditEnricher`) | 核心的审计切面 |
| 定时任务 | `plugin/DemoGadgetReportJob`(`JobHandler`) | 核心的任务管理 |
| 前端页面 | `web/src/views/plugin-demo/gadget/index.vue` | 宿主前端(当前前端不做插件化,见下) |

## 三条硬约束

1. **插件里不能有 `@SpringBootApplication`**。一个进程一个启动类,插件是被装配的模块。
2. **扩展迁移不能写 `sys_` 表**。菜单/权限点用 `PluginMenuContributor` 声明;写了会在启动时被
   `ExtMigrationLinter` 拒绝(测试 `migrationTouchingCoreTablesIsRejectedAtStartup` 守着这条)。
3. **id 段与迁移版本块要唯一**。示例插件:菜单 9100-9199、迁移版本 `901.*`。业务插件向项目负责人
   申请自己的段,不要复用。

## 前端为什么在 `web/` 里

前端目前不以库的形式发布(见 `docs/15-extension-guide.md` 第 6 节)。所以插件的**后端**是自包含的,
**页面**只能放在宿主前端的 `src/views/` 下。菜单由插件注册,`component` 指向 `plugin-demo/gadget/index`,
路由由菜单动态生成——所以除了"多一个 `.vue` 文件",前端也不需要改路由表。

如果将来前端也做插件化(运行时加载远程组件、微前端),这个页面就要跟着迁移,后端契约不变。

## 开发规范摘要

完整的约定见 `docs/16-plugin-development.md`。
