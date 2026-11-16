# shi-saas 项目长期约定

## 交付形态(2026-10-23 用户明确)

- **前后端分离**:前端**不进 jar**。交付物是两份——后端 `shi-server` 可执行 jar(仅 API)+ 前端 `web/dist` 静态产物。
- 生产部署形态:Nginx 托管 `dist`,`/api` **同源反代**到后端。
- **必须同源**,不能分域直连:后端无 CORS 配置,会话 Cookie `SameSite=Lax`(`SecurityProperties.java:36`)。若将来跨域,需 CORS(带凭证)+ `SameSite=None; Secure` + HTTPS 三件套。
- 前端 history 路由 → Nginx 需 `try_files $uri $uri/ /index.html`;`vite.config.ts` 无 `base`,默认根路径部署。

## 技术栈与工程

- Spring Boot 3 + Security + MyBatis-Plus + Flyway + MySQL + Redis;Vue 3 + TS + Ant Design Vue(单 Vue 项目,非 pnpm 工作区)。
- 后端端口 18099;dev 期前端 vite(5173)代理 `/api`、`/v3` 到 18099。
- 核心以 Maven 制品发布(`shi-spring-boot-starter`),扩展项目不 fork(ADR-8);稳定契约只有 `api`/`spi` 包。

## 文档习惯

- 里程碑/审计报告按 `docs/NN-xxx-report.md` 编号递增;结论先给判定,证据带文件与行号。
- 文档中不出现 RuoYi/若依痕迹。
