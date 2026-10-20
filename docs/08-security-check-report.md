# 安全体检落地报告

> 日期:2026-10-19 · 对应设计:[01-架构设计](01-architecture.md) 第 12 节 · 上一份:[07 数据分级](07-data-classification-report.md)
>
> 本文是对第一版实现的**重构**。第一版的问题见第 7 节。

平台管理员打开「安全体检」页(`/system/security-check`,权限 `system:security-check:view`),系统自检当前部署,逐项给出 通过 / 警告 / 失败 与整改建议。每次执行都写审计。

## 1. 结构

| 类 | 作用 |
|---|---|
| `SecurityCheck`(`id/title/severity/run`) | 一个检查项;`SecurityCheck.of(...)` 可用 lambda 定义 |
| `CheckResult`(`status/message/advice`) | 结果。**message、advice 不得包含密钥口令**(报告可能被截图转发) |
| `CheckContext` | 有类型的 `SecurityProperties`(含默认值)、`Environment`、`production()` |
| `SecurityCheckContributor` | 扩展点:把实现暴露为 Bean,体检页就会带上它的检查项 |
| `FrameworkSecurityChecks` | 框架内置 12 项 |
| `SystemSecurityChecks`(系统模块) | 需要查库的 2 项 |
| `SecurityCheckService` | 执行器与报告 |

- 检查项**在调用线程里按顺序执行**:需要查库的检查依赖请求线程上的租户上下文,所以不放进线程池。
- 单项抛异常记为失败,报告里只写异常类型,详情进日志;检查项 id 重复则启动失败。
- 报告顺序:失败 → 警告 → 通过;同状态内按严重度降序、再按 id。`production=false` 时前端提示"部分检查项不作要求"。
- **生产判定**:激活的 profile 里没有 `dev` / `test` / `local` 就按生产(没激活任何 profile 也按生产,宁严勿松)。

## 2. 内置检查项

| id | 严重度 | 检查内容(读取的都是真实配置,含默认值) |
|---|---|---|
| `https` | CRITICAL | 生产:`server.ssl.enabled=true`,或配置了 `server.forward-headers-strategy`(反向代理终止 TLS),否则失败 |
| `session-cookie` | HIGH | 生产 `cookie-secure=false` 失败;`same-site` 不是 Lax/Strict 警告 |
| `login-protection` | HIGH | `lock-threshold ≤ 0` 失败;> 10 警告;`ip-limit > 1000` 或 `account-limit > 100`(等同没有限流)警告 |
| `database-account` | HIGH | 生产:运行账号是 root/sa 等失败;口令为空失败;迁移与运行同一账号警告 |
| `flyway-state` | HIGH | 有失败的迁移 → 失败;有未执行的迁移 → 警告 |
| `actuator` | HIGH | 生产暴露 `*`、env、heapdump、threaddump、loggers 等失败;health 详情对所有人展示警告 |
| `password-policy` | MEDIUM | 最小长度 < 8 失败、< 10 警告;`max-bytes > 72`(BCrypt 会静默截断)失败;关闭字母+数字警告 |
| `security-headers` | MEDIUM | CSP 缺失/含 `unsafe-eval` 失败;缺 `frame-ancestors`/`default-src` 警告;生产 `script-src 'unsafe-inline'` 警告 |
| `api-docs` | MEDIUM | 生产放行 OpenAPI/Swagger 失败 |
| `data-encryption-key` | MEDIUM | 未配置 `SHI_DATA_KEYS_*` 警告(只显示密钥 ID,不显示密钥) |
| `redis-auth` | MEDIUM | 生产 Redis 没设口令警告(会话含权限集合,能连上 Redis 就能伪造会话) |
| `session-limits` | LOW | 并发会话数 ≤ 0 或 > 10、空闲超时 > 8 小时警告 |
| `pending-password-change`(系统模块) | HIGH | 当前租户内启用的账号被要求改密超过 24 小时仍未改 → 失败(典型:初始管理员) |
| `plaintext-sensitive-configs`(系统模块) | HIGH | 敏感参数以明文存库 → 失败,建议重新保存以加密 |

## 3. 使用

```
GET /api/v1/system/security-check      # 需要 system:security-check:view;响应 { code, data: SecurityCheckReport }
```

响应结构:`ranAt`、`durationMs`、`production`、`summary{total,passed,warned,failed}`、`items[{id,title,severity,status,message,advice}]`。

添加自己的检查项:

```java
@Component
class MyChecks implements SecurityCheckContributor {
    public List<SecurityCheck> checks() {
        return List.of(SecurityCheck.of("my-check", "我的检查", Severity.MEDIUM, ctx ->
                ctx.property("my.flag") == null ? CheckResult.warn("没有设置 my.flag", "设置它") : CheckResult.pass("已设置")));
    }
}
```

## 4. 权限

菜单 `1009 安全体检` 与权限点 `system:security-check:view` 在基线种子数据里就有(`V1.0.0.009`),**不需要新迁移**;平台套餐包含它,普通租户套餐默认不含(`SecurityCheckTest` 验证租户 10 得到 403)。

## 5. 验证

- 框架单测 `FrameworkSecurityChecksTest` 15 项:每个检查项的通过/警告/失败分支、生产与非生产的差异、Flyway 失败/待执行(Mockito)、**消息里不含数据库口令和密钥**;`SecurityCheckServiceTest` 6 项:排序、单项异常不外泄异常信息、返回 null 记失败、**在调用线程执行**、id 重复启动失败、`production` 标志。
- 集成 `SecurityCheckTest` 6 项:14 个检查项齐全且汇总一致、失败/警告都带建议;反映**真实配置**(测试上下文把登录限流放到 100000,体检发现了;配置了数据密钥,体检显示 `t1`);报告里不含数据密钥、初始管理员口令、数据库口令、JDBC 地址;401/403 与每次执行都有审计;超过 24 小时未改密被发现、改过/停用后消失;明文敏感参数被发现、重新保存后消失,报告中不含该明文。
- 前端 5 项:摘要与表格、非生产提示、重新体检、无权限跳 403、请求失败提示。
- 浏览器端到端(dev profile,临时库):14 项全部通过,显示"当前不是生产环境";`SHI_DATA_KEYS_V1` 环境变量被正确识别(显示"当前使用 v1")。

## 6. 开发库修复(重要)

第一版把两个迁移 `V1.0.0.011`、`V1.0.0.012` 留在了仓库里:它们最初会重复插入 `data:unmask`、`system:security-check:view` 这两个**基线种子里已经有**的权限点,在开发库 `shi_saas` 上执行失败,留下一条 `success=0` 的 Flyway 记录。此后应用启动会报 `Detected failed migration`,**无法启动**。

处理:

1. 删除这两个迁移文件(权限点早已存在,不需要新迁移);
2. 对开发库 `shi_saas` 做了与 `flyway repair` 等价的操作:删除 `flyway_schema_history` 中 `installed_rank=11 AND success=0` 的那一行(已备份该行内容),没有改动任何业务表;
3. 用打包后的 jar 以 dev profile 连接 `shi_saas` 启动验证:迁移通过、`/actuator/health` 为 UP。

## 7. 第一版的问题(已在本次重构中解决)

| 问题 | 后果 |
|---|---|
| 检查项读取**不存在的配置键**(`shi.security.session.cookie-http-only`、`shi.security.csrf.disabled`、`shi.security.cors.*`、`shi.data.key`)并自己猜默认值 | 检查结果与真实配置无关;CORS、CSRF 两项检查的是根本不存在的功能,永远"通过" |
| `InitialAdminPasswordCheck` 恒返回"通过"(注释写着"占位") | 假绿:初始管理员没改密也显示通过。现在是真实查库 |
| 并发执行用 `Executors.newFixedThreadPool` | 查库的检查拿不到租户上下文(fail closed 报错);每次请求新建线程池 |
| `contributors.ifAvailable(...)` | 有两个及以上 Contributor Bean 时直接抛异常,扩展点实际只能用一个 |
| `List<SecurityCheck>` 本身注册成 Bean | 与按类型收集 `SecurityCheck` 的注入冲突 |
| `future.get` 失败只打日志、不进报告;同 id 去重只有注释没有实现 | 检查"消失"而不是"失败" |
| 控制器直接返回报告,不包 `R`,也没有审计 | 与其他接口不一致;看体检结果不留痕 |
| 另有 `builtin` 包下 7 个"已废弃"空壳类和对应测试,包含互相矛盾的 id | 死代码;旧测试还有编译错误,**整个 `shi-framework` 无法编译测试** |
| 没有前端页面,而菜单 `1009` 早已存在 | 点不开 |
| 文档把"7 项内置检查"、"HTTP 接口权限正确"打了勾,实际实现是 10 项且部分不可用 | 文档与实现不符 |
| 开发库迁移失败(见第 6 节) | 应用无法启动 |

## 8. 其他一并修复的问题

- `application.yml` 的 `spring.datasource.password` 带**明文默认口令**且用户名是 `root`,与旁边"口令只从环境变量读取,不设默认值"的注释矛盾。已移除默认值;本机口令放在 `shi-server/application-local.yml`(已被 `.gitignore` 忽略,通过 `spring.config.import` 在文件存在时加载,**不会打进 jar**)。生产与 CI 仍用环境变量。**如果这个口令曾进入过任何共享仓库或备份,请轮换。**
- 登录页被重新设计后,前端测试按旧占位符("用户名"/"密码")查找输入框而失败。现在测试用 `autocomplete` 属性定位这两个输入框(语义稳定,不随文案变化),**没有改动登录页本身**。
- `ShiArchRules` 里重复的敏感字段正则已删除(统一用 `SensitiveNames`)。

## 9. 已知差距

| 项 | 说明 |
|---|---|
| HSTS / 其他响应头 | 只检查了 CSP;HSTS 由网关设置,应用侧无从判断 |
| 定时体检、历史报告 | 报告实时生成,不存库;定时体检随 1.1 的调度能力 |
| 密码哈希算法 | 默认 bcrypt;Argon2id 在 1.1 切换后再加检查 |
| 实际探测 | 不发起真实请求探测 HTTPS/响应头,只看配置;反向代理一侧的配置无法检查 |
| 多租户 | 查库的检查统计的是当前租户;平台级汇总(全部租户)尚未做 |
