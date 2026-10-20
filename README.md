# shi-saas

可长期升级、安全可验证、变更可信的企业级多租户底座。

- 后端:Spring Boot 3 + Spring Security + MyBatis-Plus + Flyway + MySQL + Redis
- 前端:Vue 3 + TypeScript + Ant Design Vue(标准 Vue 项目,npm)
- 核心作为依赖发布,扩展项目不 fork:见 [examples/shi-demo-ext](examples/shi-demo-ext)

## 文档

1. [架构设计](docs/01-architecture.md)
2. [数据库与 Flyway 迭代方案](docs/02-database-flyway.md)
3. [M0 落地报告](docs/03-m0-report.md)(骨架与关键设计验证)
4. [M1 落地报告](docs/04-m1-report.md)(认证、会话、权限;**如何运行与验证见其中第 2、3 节**)
5. [系统管理报告](docs/05-m1-system-admin-report.md)(用户/角色/参数/字典、权限即时生效)
6. [审计与字段级历史](docs/06-audit-report.md)(操作日志、登录日志、变更历史)
7. [数据分级](docs/07-data-classification-report.md)(响应默认脱敏、明文走审计过的专用接口、AES-256-GCM 加密、覆盖率测试)
8. [安全体检](docs/08-security-check-report.md)(14 项检查、`SecurityCheckContributor` 扩展点;**含开发库迁移失败的修复说明**)

## 快速开始

```bash
# 后端测试:需要 MySQL 与 Redis,环境变量见 M1 报告第 2 节;未设置时相关测试会被跳过
mvn clean test

# 前端
cd web && npm install && npm run typecheck && npm test && npm run build
```

## 状态

- M0 骨架与设计验证:完成
- M1 认证与会话、权限:完成
- 系统管理(用户/角色/参数/字典):完成
- 审计与字段级历史:完成
- 数据分级:完成(重构后;见 07 号文档)
- 安全体检:完成(重构后;见 08 号文档)。后端 192 项、前端 65 项测试通过,另有浏览器端到端
- 下一步(1.0.0 范围,按优先级):租户/套餐/菜单管理 → 导出引擎(1.3)

## 本机配置

数据库口令等不要写进 `application.yml`。本机开发把它们放在 `shi-server/application-local.yml`(已被 `.gitignore` 忽略,文件存在时自动加载,不会打进 jar):

```yaml
spring:
  datasource:
    password: "你的口令"
```

## 环境变量

| 变量 | 用途 | 必填 |
|---|---|---|
| `SHI_DB_URL` / `SHI_DB_USER` / `SHI_DB_PASSWORD` | 数据库连接 | 必填 |
| `SHI_REDIS_HOST` / `SHI_REDIS_PORT` | Redis 连接 | 必填 |
| `SHI_REDIS_DATABASE` | Redis 库编号 | 默认 9 |
| `SHI_INIT_ADMIN_USERNAME` / `SHI_INIT_ADMIN_PASSWORD` | 初始管理员账号 | 推荐设置 |
| `SHI_DATA_KEYS_<ID>`(如 `SHI_DATA_KEYS_V1`)| 数据加密密钥:32 字节随机数的 Base64(`openssl rand -base64 32`) | 敏感参数/加密列需要 |
| `SHI_DATA_ACTIVE_KEY` | 加密新数据所用的密钥 ID(只配一个密钥时可省略) | 配多个密钥时必填 |
| `SHI_FLYWAY_USER` / `SHI_FLYWAY_PASSWORD` | 独立迁移账号(与运行账号分离) | 推荐设置 |
