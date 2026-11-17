# shi-saas

可长期升级、安全可验证、变更可信的企业级多租户底座。

- 后端:Spring Boot 3 + Spring Security + MyBatis-Plus + Flyway + MySQL + Redis
- 前端:Vue 3 + TypeScript + Ant Design Vue(标准 Vue 项目,npm)
- 核心作为依赖发布,业务以**插件 jar** 交付:见 [examples/shi-plugin-demo](examples/shi-plugin-demo)
- 许可证:[MIT](LICENSE)

## 交付形态

**前后端分离,两份产物**:

| 产物 | 说明 |
|---|---|
| `shi-server-1.0.0.jar` | 仅 API(端口 18099),自带 Flyway 迁移与初始管理员 |
| `web/dist` | 静态站点,由 Nginx 托管,`/api` 同源反代到后端 |

必须同源部署:会话 Cookie 是 `SameSite=Lax`,后端没有开 CORS。容器编排见 [deploy/](deploy),
运维细节见 [14 号文档](docs/14-deployment-ops.md)。

## 文档

1. [架构设计](docs/01-architecture.md)
2. [数据库与 Flyway 迭代方案](docs/02-database-flyway.md)
3. [M0 落地报告](docs/03-m0-report.md)(骨架与关键设计验证)
4. [M1 落地报告](docs/04-m1-report.md)(认证、会话、权限;**如何运行与验证见其中第 2、3 节**)
5. [系统管理报告](docs/05-m1-system-admin-report.md)(用户/角色/参数/字典、权限即时生效)
6. [审计与字段级历史](docs/06-audit-report.md)(操作日志、登录日志、变更历史)
7. [数据分级](docs/07-data-classification-report.md)(响应默认脱敏、AES-256-GCM 加密、覆盖率测试)
8. [安全体检](docs/08-security-check-report.md)(14 项检查、`SecurityCheckContributor` 扩展点)
9. [租户、套餐、菜单](docs/09-tenant-package-menu-report.md)(平台管理、授权即时生效)
10. [本地化文件存储](docs/10-file-storage-report.md)(`FileStorage` SPI、魔数校验、SHA-256)
11. [通知设计](docs/11-notification-design.md)(1.3 的设计稿,代码未落地)
12. [1.0.0 发布就绪审计](docs/12-1.0.0-readiness-audit.md)
13. [1.0.0 封装检查](docs/13-1.0.0-packaging-gap.md)(缺什么、怎么补的,**修复记录见第 10 节**)
14. [部署与运维](docs/14-deployment-ops.md)(环境变量、升级、备份、密钥轮换、故障排查)
15. [扩展开发指南](docs/15-extension-guide.md)(扩展点、领域事件、前端扩展、升级核心)
16. [插件开发与投放](docs/16-plugin-development.md)(业务做成插件 jar、`plugins/` 投放、菜单与迁移分段)

## 快速开始(开发)

```bash
# 后端:需要 MySQL 与 Redis,环境变量见 14 号文档第 2 节;未设置时相关测试会被跳过
mvn clean test

# 前端
cd web && npm install && npm run typecheck && npm test && npm run build
```

## 装一个业务插件

```bash
mvn -pl examples/shi-plugin-demo -am package
cp examples/shi-plugin-demo/target/shi-plugin-demo-1.0.0.jar shi-server/plugins/
cd shi-server && java -Dloader.path=plugins -jar target/shi-server-1.0.0.jar
```

重启后侧栏出现「示例插件 › 示例业务」;删掉那个 jar 再重启,功能随之下线,主包不用重打。
约定与排障见 [16 号文档](docs/16-plugin-development.md)。

## 生产部署

```bash
cd deploy
cp .env.example .env      # 改掉所有 change-me
docker compose up -d --build
```

打开 `http://<host>:8080`,用 `.env` 里的初始管理员登录(首次登录强制改密)。

## 状态(1.0.0)

| 能力 | 状态 |
|---|---|
| 租户/套餐/菜单、用户/角色/部门/字典/参数 | 完成 |
| 认证与会话、权限即时生效、数据权限 | 完成 |
| 审计与字段级历史、数据分级与脱敏加密 | 完成 |
| 安全体检、定时任务、文件存储 | 完成 |
| `shi-spring-boot-starter`、`shi-test`、扩展迁移 | 完成 |
| 6 个扩展点(`api`/`spi` 契约) | 完成 |
| 领域事件(租户创建、用户创建) | 完成 |
| 幂等键 `Idempotency-Key` | 完成(后端;前端按需接入) |
| 前后端分离部署件(Dockerfile / Nginx / compose) | 完成 |
| 架构门禁(模块边界、写接口必带审计) | 完成 |
| 通知、导入导出、变更流水线 | 1.2 / 1.3 |
| 密码策略与历史、TOTP、会话管理、权限诊断 | 1.1 |

## 契约与兼容

只有 `module-system` 的 `api`、`spi` 包和 `framework` 里标注为扩展点的接口属于稳定契约,
其余内部实现随时可变(ArchUnit 会拦住跨模块依赖内部包)。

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

完整清单与说明见 [14 号文档](docs/14-deployment-ops.md)第 2 节;最常改的几个:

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
