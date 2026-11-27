# shi-saas

可长期升级、安全可验证、变更可信的企业级多租户底座。

- 后端:Spring Boot 3 + Spring Security + MyBatis-Plus + Flyway + MySQL + Redis
- 前端:Vue 3 + TypeScript + Ant Design Vue(标准 Vue 项目,npm)
- 核心作为依赖发布,业务以**插件 jar** 交付:见 [plugins/shi-plugin-demo](plugins/shi-plugin-demo)
- 许可证:[MIT](LICENSE)

## 交付形态

**前后端分离,两份产物**:

| 产物 | 说明 |
|---|---|
| `shi-server-1.0.0.jar` | 仅 API(端口 18099),自带 Flyway 迁移与初始管理员 |
| `web/dist` | 静态站点,由 Nginx 托管,`/api` 同源反代到后端 |

必须同源部署:会话 Cookie 是 `SameSite=Lax`,后端没有开 CORS。仓库暂未提供编排件
(只有 `web/Dockerfile` 与 `web/nginx.conf`),手工部署步骤见 [04 部署与运维](docs/04-部署与运维.md)。

## 文档

当前只保留 4 篇正式文档,**只有这几篇代表现状**:

1. [01 架构设计](docs/01-架构设计.md) — 仓库结构、模块边界、扩展契约;**第 0 节是「已完成 / 未完成」清单**
2. [02 数据库与迁移](docs/02-数据库与迁移.md) — 表规范、Flyway 版本方案、19 个迁移脚本清单
3. [04 部署与运维](docs/04-部署与运维.md) — 环境变量、升级、备份、密钥轮换、故障排查
4. [06 插件开发与投放](docs/06-插件开发与投放.md) — 业务做成插件 jar、`plugins/` 投放、装/停用生命周期

扩展点(SPI)、领域事件与升级模型并入 01 号文档第 4 节,不再单列「扩展开发指南」。

## 快速开始(开发)

```bash
# 后端:需要 MySQL 与 Redis,环境变量见 04 号文档第 2 节
mvn clean package -DskipTests

# 前端
cd web && npm install && npm run typecheck && npm run build
```

## 测试约定

**本项目不提交单元测试。** 测试代码由开发者本地维护,不进仓库:

- `**/src/test/`(后端)、`**/*.test.ts` / `**/*.spec.ts`(前端)已在 `.gitignore` 中忽略;
- 需要验证时,在本地临时编写并运行,验证完不必提交;
- CI 只做编译与打包校验(`mvn -DskipTests package` + `npm run typecheck/build`),不跑测试。

## 装一个业务插件

```bash
mvn -pl plugins/shi-plugin-demo -am package
cp plugins/shi-plugin-demo/target/shi-plugin-demo-1.0.0.jar shi-server/plugins/
cd shi-server && java -Dloader.path=plugins -jar target/shi-server-1.0.0.jar
```

重启后侧栏出现「示例插件 › 示例业务」;删掉那个 jar 再重启,功能随之下线,主包不用重打。
约定与排障见 [06 号文档](docs/06-插件开发与投放.md)。

## 生产部署

仓库目前**没有随附 compose/Helm/后端 Dockerfile**(已列在 01 号文档第 0 节的未完成项)。手工四件套:

```bash
# 1) 准备 MySQL 8.4 + Redis 7,建库 shi_saas,配好迁移账号(DDL)与运行账号(仅 DML)
# 2) 后端(要装插件时加 -Dloader.path=plugins)
java -jar shi-server/target/shi-server-1.0.0.jar
# 3) 前端
cd web && npm ci && npm run build        # 产物 dist/ 交给 Nginx
# 4) Nginx:/ 指向 dist,/api 同源反代到 18099
```

用 `SHI_INIT_ADMIN_USERNAME` / `SHI_INIT_ADMIN_PASSWORD` 指定初始管理员,首次登录强制改密。
完整变量与排障见 [04 部署与运维](docs/04-部署与运维.md)。

## 状态

完整清单(含未完成项与计划版本)见 [01 架构设计第 0 节](docs/01-架构设计.md)。

| 能力 | 状态 |
|---|---|
| 租户/套餐/菜单、用户/角色/部门/字典/参数 | 完成 |
| 认证与会话、权限即时生效、数据权限 | 完成 |
| 审计与字段级历史、数据分级与脱敏加密 | 完成 |
| 定时任务、文件存储 | 完成 |
| `shi-spring-boot-starter`、扩展迁移 | 完成 |
| 5 个扩展点(`api` / `spi` / `framework.plugin` 契约) | 完成 |
| 领域事件(租户创建等) | 完成 |
| 幂等键 `Idempotency-Key` | 完成(后端;前端按需接入) |
| 插件体系(投放 / 菜单归属 / 模块已关闭 / 配置级停用) | 完成 |
| 架构门禁(模块边界、写接口必带审计) | 完成 |
| 通知、导入导出、API Key、Webhook、租户配额 | 未开始(通知有设计稿) |
| 变更流水线(策略/审批/预演/撤销) | 未开始 |
| 密码策略与历史、TOTP、会话管理、权限诊断 | 未开始 |
| 部署编排件(Dockerfile / compose / Helm)、CI 配置入库、E2E | 未完成(仅有 `web/Dockerfile` 与 `web/nginx.conf`) |

## 契约与兼容

只有三类包属于稳定契约:`module-system` 的 `api`、`spi`,以及 `framework` 的 `plugin`(插件接入),
其余内部实现随时可变(跨模块依赖内部包靠代码评审把关,japicmp 检查这三类包的二进制兼容)。

```bash
# 二进制兼容检查(与上一个发布版本比)
mvn -P compat verify -Djapicmp.baseline=1.0.0

# 发布到制品仓库(带源码包与 javadoc、GPG 签名)
mvn -P release deploy
```

`distributionManagement` 需要按实际仓库补充(私有 Nexus / GitHub Packages)。

## 本机配置

数据库口令等不要写进 `application.yml`。本机开发把它们放在 `shi-server/application-local.yml`(已被 `.gitignore` 忽略,文件存在时自动加载,不会打进 jar):

```yaml
spring:
  datasource:
    password: "你的口令"
```

## 环境变量

完整清单与说明见 [04 号文档](docs/04-部署与运维.md)第 2 节;最常改的几个:

| 变量 | 用途 | 必填 |
|---|---|---|
| `SHI_DB_URL` / `SHI_DB_USER` / `SHI_DB_PASSWORD` | 数据库连接(运行时账号,仅 DML) | 必填 |
| `SHI_REDIS_HOST` / `SHI_REDIS_PORT` | Redis 连接 | 必填 |
| `SHI_REDIS_DATABASE` | Redis 库编号 | 默认 9 |
| `SHI_INIT_ADMIN_USERNAME` / `SHI_INIT_ADMIN_PASSWORD` | 初始管理员账号 | 推荐设置 |
| `SHI_DATA_KEYS_<ID>`(如 `SHI_DATA_KEYS_V1`)| 数据加密密钥:32 字节随机数的 Base64(`openssl rand -base64 32`) | 敏感参数/加密列需要 |
| `SHI_DATA_ACTIVE_KEY` | 加密新数据所用的密钥 ID(只配一个密钥时可省略) | 配多个密钥时必填 |
| `SHI_STORAGE_ROOT` | 文件存储根目录(多节点需为共享卷) | 默认 `./data/files` |
| `SHI_STORAGE_MAX_FILE_SIZE` | 单文件上限,如 `20MB` | 默认 `20MB` |
| `SHI_FLYWAY_USER` / `SHI_FLYWAY_PASSWORD` | 独立迁移账号(与运行账号分离) | 推荐设置 |
| `SHI_LOG_FORMAT` | `text` / `json` | 默认 `text` |
| `SHI_IDEMPOTENCY_ENABLED` / `SHI_IDEMPOTENCY_TTL_SECONDS` | 幂等键开关与 TTL | 默认开启 / 600 |
