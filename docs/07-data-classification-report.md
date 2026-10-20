# 数据分级落地报告

> 日期:2026-10-19 · 对应设计:[01-架构设计](01-architecture.md) 第 9 节 · 上一份:[06 审计与字段级历史](06-audit-report.md)
>
> 本文是对第一版实现的**重构**。第一版的问题见第 7 节。

**一次声明,处处生效**:在字段上声明级别,响应、审计、加密存储各出口统一处理,业务代码不关心脱敏细节。

## 1. 行为矩阵

| 级别 | 接口响应 | 审计 | 说明 |
|---|---|---|---|
| `PUBLIC` / `INTERNAL`(默认) | 明文 | 记原值 | |
| `CONFIDENTIAL` | **默认脱敏**(邮箱 `a***@x.com`) | 记脱敏值 | 与响应用同一个脱敏工具,两处表现一致 |
| `RESTRICTED` | **默认脱敏**(手机 `138****5678`,其他 `******`) | 只记"已变更",不记任何值 | 密码、手机号、证件号、密钥 |

- **明文只能走专门的接口**:持有 `data:unmask` 也不会让普通接口返回明文。需要明文的接口在返回前调用 `UnmaskContext.allow()`,并必须带 `@AuditLog`。开关只对当前请求有效,序列化时再校验一次权限。现有的一个实例:`GET /api/v1/system/users/{id}/sensitive`(查看邮箱、手机号明文),每次调用都写审计(谁、何时、看了谁),审计里没有任何明文。
- **显式不脱敏**:`@DataClass(value = RESTRICTED, mask = NONE)` 表示"这个字段就是要在响应里给出"(例如重置密码时一次性口令 `generatedPassword`),审计与日志仍按 `RESTRICTED` 处理。
- 脱敏只作用于 **String** 属性(脱敏后类型会变)。高级别标在非 String 上会在首次序列化时直接失败,架构测试也会提前发现。

## 2. 组成

| 类 | 作用 |
|---|---|
| `@DataClass`、`Level`、`MaskType` | 声明:级别、展示名、脱敏方式(`DEFAULT/NONE/PARTIAL/FULL/MOBILE/EMAIL/ID_CARD/BANK_CARD`) |
| `SensitiveNames` | 敏感字段名约定(password/secret/token/credential/api_key/id_card/mobile/phone/email),**全项目唯一一份**,审计兜底与架构测试共用 |
| `SensitiveDataMasker` | 脱敏工具,格式不符时退回 PARTIAL;1 个字符的值也会被完全隐藏 |
| `DataClassSerializerModifier` | Jackson:只替换属性的"值序列化器",属性名、null 处理、`@JsonInclude`、Long→字符串都不受影响;通过 `Module` Bean 注册到 MVC 的 ObjectMapper |
| `UnmaskContext` | 请求级明文开关 |
| `DataCipher` | AES-256-GCM 应用层加密 |
| `EncryptedTypeHandler` | 整列加密的 MyBatis 类型处理器 |
| `SensitiveFieldArchRule`(shi-test) | 覆盖率规则,已加入 `ArchitectureTest` |

### 在哪里声明

**实体**(审计用)和**响应 DTO**(脱敏用)两处都要标。示例:

```java
public record UserResp(
        Long id,
        @DataClass(value = Level.CONFIDENTIAL, mask = MaskType.EMAIL, label = "邮箱") String email,
        @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "手机号") String mobile, ...) {}
```

### 覆盖率规则(ArchUnit)

- 实体(`@TableName`)和响应 DTO(类名以 `Resp` 结尾)里,名称含敏感词的 String 字段必须有 `@DataClass`(哪怕是 `PUBLIC`,也要有人明确决定)。请求 DTO 不在范围内。
- 高级别且未显式 `mask = NONE` 的字段必须是 String。
- 第一次运行就抓出一个存量遗漏:`SysTenant.contactPhone`。

## 3. 加密

```
SHI_DATA_KEYS_V1=<32 字节随机数的 Base64>     # openssl rand -base64 32
SHI_DATA_ACTIVE_KEY=v1
```

- 密文 `enc:v1:<keyId>:<base64url(iv ‖ 密文 ‖ tag)>`:前缀明确,不会和 `$2a$` 之类的哈希混淆;每次随机 IV;**密钥 ID 作为 AAD 参与认证**,改 ID 或密文都解密失败。
- **轮换**:新增 `SHI_DATA_KEYS_V2`,把 `SHI_DATA_ACTIVE_KEY` 改成 `v2`;读取按密文里的密钥 ID 选钥,旧数据照常可读。
- 密钥必须是 32 字节的 Base64,**配置错误启动即失败**(不再有"不足 16 字节用 0 补齐"这种静默弱化)。错误信息不回显密钥内容。
- 未配置密钥时加密直接抛异常,绝不退回明文。不带前缀的值读取时原样返回(存量明文的过渡);带前缀但解不开一律抛异常,不会返回乱码或空。
- **敏感参数**(`sys_config.sensitive = 1`)现在加密存库:新建/修改时加密,改成敏感时把已有明文一并加密,`ConfigService.getValue` 内部读取时解密;接口始终返回 `******`。没有配置密钥时拒绝保存敏感参数。存量明文行在下次保存时加密,**安全体检会列出尚未加密的敏感参数**。
- 整列加密用 `@TableField(typeHandler = EncryptedTypeHandler.class)`(实体需 `autoResultMap = true`);同一列里"是否加密取决于行"的情况(如敏感参数)在服务里直接用 `DataCipher`。

## 4. 前端

- 用户编辑框里邮箱、手机号一开始是脱敏值。**只有用户改动过才提交**(留空字符串表示清空),否则会把真实号码覆盖成 `138****5678`。服务端对邮箱再加一道保护:提交值恰好等于当前值的脱敏展示时视为"未修改"。
- 持有 `data:unmask` 的用户在编辑框里有"查看邮箱和手机号明文(将记入审计)"链接;只替换用户还没改动过的字段,不覆盖正在输入的内容。

## 5. 验证

后端 **192 项**测试通过(含本阶段新增:`SensitiveDataMaskerTest` 6、`DataCipherTest` 6、`EncryptedTypeHandlerTest` 4、`DataClassSerializerModifierTest` 9、`SensitiveFieldArchRuleTest` 3、`DataClassTest` 9);前端 65 项。另做了浏览器端到端:创建用户后列表/详情/创建响应都是脱敏值;`/sensitive` 返回明文且审计表有两条"查看敏感信息";紧接着再查详情仍是脱敏值;编辑框点"查看明文"后输入框变明文。

`DataClassTest` 覆盖:所有用户响应脱敏而库里是明文;回显的脱敏邮箱不会覆盖真实邮箱;一次性口令仍可返回且能登录;`/sensitive` 返回明文、审计无明文;无权限 403 且失败被审计、未登录 401、其他租户 403;**权限不扩大可见范围**(数据范围外 404);改为敏感时加密存量明文;存量明文行仍可读,保存后加密。

## 6. 已知差距

| 项 | 说明 |
|---|---|
| 日志 | "RESTRICTED 禁止进日志"目前靠约定(实体不要 `toString` 打印),没有自动拦截 |
| 导出 / AI 适配 | 随 1.3 导出引擎与 2.x MCP 适配层落地 |
| 盲索引 | 加密列不能模糊查询,精确查询需要盲索引 |
| 密钥来源 | 只支持环境变量/本地配置,未接 KMS;轮换后的旧数据重加密需要迁移工具 |
| 嵌套对象 | 脱敏对 DTO 的顶层与嵌套 bean 都生效(Jackson 递归),但集合里的 `Map<String,String>` 不处理 |
| 手机号回显 | 手机号格式校验不接受 `*`,所以回显的脱敏手机号会被 400 拒绝;前端靠"不改不提交"规避 |

## 7. 第一版的问题(已在本次重构中解决)

| 问题 | 后果 |
|---|---|
| `DataClassSerializerModifier` 只是个 Bean,**从未注册到 Jackson** | 响应脱敏根本没有生效 |
| 自己重写 `serializeAsField`、反射读字段、`writeStringField` | 绕过 `@JsonInclude`/getter/Long→字符串;Long、Integer 被写成字符串;null 被写出 |
| 持有 `data:unmask` 就让**所有**响应明文,另用一个永不清理的 `ThreadLocal` 记"看过明文",没人消费 | 违背"每次查看明文都写审计";线程池线程上会泄漏 |
| 运行时靠字段名兜底脱敏 | 未知字段被悄悄替换成 `***`;漏标应该让 CI 失败,而不是在运行时猜 |
| `EncryptedTypeHandler`:静态全局密钥;不足 16 字节用 0 补齐;**解密忽略密文里的密钥 ID**;任何以 `$` 开头的值都当密文 | 弱密钥;轮换不可用;`$2a$` 哈希会触发解密异常 |
| 没有任何地方注册类型处理器;`EncryptedTypeHandlerRegistry` 是空壳 | 加密能力实际不可用;敏感参数仍是明文 |
| `@DataClass.encrypted`、`MaskType.PASSWORD`(与 FULL 重复)、`confidentialUnmasked` | 声明了但没有任何作用,误导使用者 |
| 覆盖率规则排除了 `dto` 包,且没有被任何测试引用;敏感名称正则在三处各写一份且不一致 | 响应 DTO 恰恰漏检;规则等于没有 |
| 迁移 `V1.0.0.011` 重复插入已存在的权限点而失败,留下一条失败的 Flyway 记录;随后改成"空占位"文件 | **应用无法启动**("Detected failed migration")。已删除两个占位迁移,并修复开发库(见 08 号文档第 6 节) |
