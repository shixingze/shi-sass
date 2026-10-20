# shi-saas M1 落地报告(认证、会话与权限)

> 日期:2026-10-18 · 对应设计:[01-架构设计](01-architecture.md) 第 5–7 节 · 上一阶段:[03-M0 落地报告](03-m0-report.md)

M1 的第一部分:**认证与会话**,以及**权限**。审计与字段级历史、数据分级、安全体检、系统管理页面属于 1.0.0 范围但尚未开始,见第 7 节。

## 1. 交付物

| 能力 | 位置 | 说明 |
|---|---|---|
| 登录主体 `ShiPrincipal` | framework/security | 租户、执行者类型、被代表用户、权限集合、数据范围;为视角预览与 AI 委托预留字段;序列化进 Redis 会话 |
| 过滤链与会话 | `ShiSecurityAutoConfiguration` | 服务端会话 + httpOnly Cookie、CSRF(双提交 Cookie)、统一 JSON 错误、安全响应头、并发会话上限、方法级鉴权 |
| 登录 / 登出 / 我是谁 / 改密 | module-system `AuthController`、`LoginService`、`AuthService` | 租户编码 + 用户名 + 密码 |
| 登录限流与账号锁定 | `LoginRateLimiter`(Redis)、`SysUserMapper` | IP 与账号两个维度限流;连续失败锁定 |
| 登录日志 | `LoginLogService`、`sys_login_log` | 成功与失败都写,真实失败原因只在日志里 |
| 初始管理员 | `PlatformAdminInitializer` | 首次启动创建;密码来自环境变量或随机生成(只显示一次);强制首次改密 |
| 强制改密 | `PasswordChangeRequiredFilter` | 服务端拦截,改密前只能访问 me / password / logout |
| 权限加载 | `RbacAuthorizationLoader` | 功能权限 = 角色菜单 ∩ 套餐菜单;数据范围多角色取并集 |
| 接口鉴权 | `@PreAuthorize("@ss.has('…')")`、`ShiPermissionService` | 部门接口已全部声明权限 |
| 数据权限 | `@DataScope`、`ShiDataPermissionHandler`、`DataScopeBypass` | 部门/本人/自定义范围,fail closed |
| 测试套件新增 | shi-test | `EndpointSecurityVerifier`、`RedisTestSupport`、`ShiTestSecurity`、`MySqlTestDatabase.registerFresh` |
| 前端 | web/src | 登录页、改密页、403 页、认证 store、路由守卫、`v-permission`、按权限过滤菜单 |

已移除 M0 的开发用 `X-Tenant-Id` 请求头过滤器:**租户现在只来自已认证的会话主体**。

## 2. 如何运行

后端需要 **MySQL 和 Redis**。集成测试需要的环境变量:

```bash
export SHI_IT_MYSQL_ADMIN_URL="jdbc:mysql://127.0.0.1:3306/"   # 需要能创建/删除库的账号,见 deploy/local/dev-mysql-setup.sql
export SHI_IT_MYSQL_ADMIN_USER="shi_it"
export SHI_IT_MYSQL_ADMIN_PASSWORD="..."
export SHI_IT_REDIS_HOST="127.0.0.1"                           # 刻意不默认连 6379,避免污染你正在用的 Redis
export SHI_IT_REDIS_PORT="6380"                                # 建议另起一个临时 Redis 实例
mvn clean test
```

未设置时,依赖 MySQL/Redis 的测试被**跳过**(不是失败)。

运行发行版(本地开发):

```bash
export SHI_DB_URL=... SHI_DB_USER=... SHI_DB_PASSWORD=...
export SHI_REDIS_HOST=... SHI_REDIS_PORT=...
export SHI_INIT_ADMIN_PASSWORD='至少 10 位且含字母和数字'      # 可省略,省略则随机生成并只在日志里显示一次
java -jar shi-server/target/shi-server-1.0.0-SNAPSHOT.jar --spring.profiles.active=dev
cd web && npm run dev     # http://localhost:5173 ,登录:租户编码 platform,用户名 admin
```

- 本机口令不要写进 `application.yml`:复制 `shi-server/config/application-local.yml.example` 为 `application-local.yml`(已被 `.gitignore` 忽略)填写,在 `shi-server/` 目录下用 `--spring.profiles.active=dev,local` 启动。运行账号用 `shi_app`(仅 DML),迁移账号用 `shi_migrator`,建账号脚本见 `deploy/local/dev-mysql-setup.sql`。
- `dev` profile 只做三件事:放行 OpenAPI 文档、放宽 CSP 以便使用 Swagger UI、把会话 Cookie 的 `Secure` 关掉(本地用 http)。**生产不要启用**,生产必须 HTTPS。
- 反向代理场景下不要随意开启 `server.forward-headers-strategy`:`ClientInfo` 取 `getRemoteAddr()`,代理头可被伪造会绕过按 IP 的限流。

## 3. 验证结果

在 MySQL 8.0.41 + Redis 5.0.9 上:**后端 57 项测试全部通过**;前端 **32 项**与类型检查、构建全部通过;另做了一次**真实浏览器端到端**。

| 验证事项 | 方式 | 结果 |
|---|---|---|
| 登录必须带 CSRF 令牌(缺失 → 403,码 2006) | 真实 HTTP | 通过 |
| 会话 Cookie `HttpOnly` + `SameSite=Lax`;CSRF Cookie 前端可读;JS 看不到会话 Cookie | 真实 HTTP + 浏览器 | 通过 |
| 租户不存在 / 账号不存在 / 密码错误 → 完全相同的 401 + 2002 | 真实 HTTP | 通过 |
| 真实失败原因写入登录日志(TENANT_NOT_FOUND、BAD_CREDENTIALS、LOCKED、DISABLED、RATE_LIMITED) | 真实 HTTP + 查库 | 通过 |
| 连续失败 3 次锁定;锁定期间密码正确也失败且对外无差别;解锁后恢复 | 真实 HTTP | 通过 |
| 停用账号无法登录 | 真实 HTTP | 通过 |
| 并发会话上限,超出淘汰最旧;管理员踢出该用户所有会话 | 真实 HTTP | 通过 |
| 首次登录强制改密:改密前其他接口 403(码 2005);弱密码/原密码错误/新旧相同被拒 | 真实 HTTP + 浏览器 | 通过 |
| 改密后换 Session ID,旧会话不可重放;旧密码失效 | 真实 HTTP | 通过 |
| 登出后旧会话不可重放 | 真实 HTTP + 浏览器 | 通过 |
| 登录后第一个写请求无需额外 GET 即可通过 CSRF | 回归测试 | 通过(见发现 1) |
| IP 维度限流(超过 60 次尝试第 61 次返回 429 / 2003) | 真实 HTTP | 通过 |
| 超长输入在哈希之前被拒绝(防哈希 DoS) | 真实 HTTP | 通过 |
| 安全响应头(CSP、nosniff、DENY、Referrer-Policy、Permissions-Policy);`/actuator/env`、API 文档默认不可访问 | 真实 HTTP | 通过 |
| 初始管理员只创建一次、密码带算法前缀、强制改密、绑定角色 | 真实库 | 通过 |
| 功能权限 = 角色菜单 ∩ 套餐;停用角色、其他租户的角色不生效 | 真实库 | 通过 |
| 多角色数据范围取并集;自定义范围合并部门集合 | 真实库 | 通过 |
| 部门列表按数据范围过滤(全部/本部门及子部门/仅本部门/自定义/仅本人/无范围/并集) | MockMvc 矩阵 | 通过 |
| 范围外按 id 读取/修改/删除/挂载子部门 → 404(不泄漏存在性) | 真实 HTTP | 通过 |
| 没有登录主体 → 看不到任何数据;显式绕过只绕过数据权限、不绕过租户隔离 | 真实库 | 通过 |
| 未登录 401、缺权限 403、有权限通过(部门 5 个接口全矩阵) | MockMvc | 通过 |
| **每个 `/api/**` 接口都声明权限或在白名单** | `EndpointSecurityVerifier` | 通过 |
| 扩展项目零配置获得认证、会话、初始管理员 | `shi-demo-ext` | 通过 |
| 浏览器:未登录跳登录页 → 登录 → 强制改密 → 直接访问部门页被拦(API 返回 2005)→ 改密 → 访问部门页 → 新增部门 → 登出 → 会话失效 | 真实浏览器 | 通过 |

## 4. M1 发现并修正的问题

1. **登录后 CSRF 令牌丢失**:Spring Security 的 `CsrfAuthenticationStrategy` 在登录时只清掉旧 Cookie,新令牌是延迟生成的,登录响应里没有新 Cookie,导致前端登录后的**第一个**写请求被拒。此前所有测试在登录与首个写请求之间恰好有一次 GET,把问题掩盖了。已改为登录与刷新会话时显式生成并写出新令牌,并加回归测试。
2. **Ant Design Vue 表单必须传 `model`,否则 `@finish` 永远不触发**:三个表单(登录、改密、新增部门)原本都不会提交。前端单测暴露,已修复。
3. **`MockMvc` 的 `csrf()` 会污染同一上下文里的真实 HTTP 请求**:它把共享过滤器的 `CsrfTokenRepository` 整体替换成基于 Session 的实现。`ShiTestSecurity` 改为手工携带 Cookie + 请求头,并在类注释里写明原因。
4. **方法级鉴权的异常没有被统一处理**:`@PreAuthorize` 在 Controller 内抛出的 `AccessDeniedException` 会被全局 `Exception` 处理器吞掉返回 500。已补充专门的 403/401 处理。
5. **开发 profile 会把密码哈希打到日志**:`com.shi.saas` 的 DEBUG 会打印 MyBatis 参数。已把 `SysUserMapper` 单独调回 INFO。
6. **测试夹具互相污染**:共享库里一个测试新增的部门影响了另一个测试的断言;改为让会改全局状态的测试类使用独立新库,矩阵测试不再创建真实数据。

## 5. 与设计的偏差、已知差距

| 项 | 说明 | 计划 |
|---|---|---|
| 权限变更后不即时生效 | 已解决:权限版本号机制,见 [05-系统管理后端](05-m1-system-admin-report.md) | — |
| 验证码未实现 | 设计中"失败 N 次后触发验证码";目前由账号锁定 + 双维度限流覆盖暴力破解 | 1.1.0 与 MFA 一并设计 |
| 密码算法 | 使用 `DelegatingPasswordEncoder` 的默认 bcrypt(最多 72 字节,策略已限制);设计写的是 Argon2id 优先 | 引入 BouncyCastle 后切换默认算法,旧哈希登录时自动升级(`upgradeEncoding` 已接入) |
| 会话使用 JDK 序列化 | `ShiPrincipal` 以 JDK 序列化存入 Redis。Redis 是信任边界内的组件,但必须启用认证并限制网络访问 | 评估切换为 JSON 序列化 |
| 租户级密码策略 | 目前是平台默认值(`shi.security.password.*`) | 1.1.0 存放在 `sys_config` |
| 角色/用户/参数/字典管理接口 | 已完成后端,见 [05](05-m1-system-admin-report.md);页面、菜单/租户/套餐管理接口待做 | 下一段 |
| 前端布局 | 窄屏(约 450px)下侧栏占宽过大 | 加响应式断点与图标后处理 |
| Ant Design Vue 体积 | 主包约 870KB | 按需引入 |
| Redis 版本 | 验证用 5.0.9(本机),设计目标 7;CI 使用 7 | 在 7 上再跑一遍 |
| Docker / Testcontainers 回退路径 | 仍未实际运行 | 有 Docker 环境时验证 |

## 6. 安全设计要点(便于评审)

- **租户只来自会话主体**,请求头/参数/请求体里的租户字段不被采信;未登录访问租户表 fail closed。
- **登录失败信息不可区分**,真实原因只进日志;不存在的账号也会做一次哈希比对,避免通过耗时枚举账号。
- **多层防暴力破解**:IP 限流、账号限流、连续失败锁定、改密接口的原密码校验限流;输入长度上限在哈希之前生效。
- **会话**:服务端存储、`HttpOnly` + `SameSite`、登录与改密后换 Session ID、并发上限、可被管理员踢出。
- **CSRF**:双提交 Cookie;令牌在登录/改密后立即轮换。
- **授权默认拒绝**:`/api/**` 必须登录;新接口没有 `@PreAuthorize` 会被 `EndpointSecurityVerifier` 判违规。
- **数据权限 fail closed**:没有主体看不到数据;绕过必须显式调用 `DataScopeBypass`,且不绕过租户隔离。
- **范围外资源表现为"不存在"**,不泄漏存在性。

## 7. 1.0.0 范围内尚未开始

按优先级:

1. **审计与字段级历史**:`@AuditLog`、`AuditDiff`、历史查询与前端 `AuditHistoryDrawer`;`OperatorProvider` 已就绪(创建人/更新人已自动填充)。
2. **数据分级**:`@DataClass`、响应脱敏、审计/日志处理、加密类型处理器、覆盖率测试。
3. **系统管理**:用户、角色(含菜单授权与套餐交集校验)、部门完善、菜单、字典、参数的接口与页面,权限版本号机制。
4. **安全体检**与 SPI(`SecurityCheckContributor` 等),japicmp 接入。
