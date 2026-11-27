/**
 * 数据分级:字段上声明一次,所有出口统一处理。
 *
 * <p>{@code @DataClass} 在字段或 record 组件上声明级别(公开 / 内部 / 机密 / 受限),
 * 由 {@code DataClassSerializerModifier} 负责响应脱敏;{@code EncryptedTypeHandler} 负责落库加密
 * (AES-GCM,密文带 keyId 前缀以支持轮换);审计与日志共用同一份敏感字段名清单 {@code SensitiveNames}。
 *
 * <p>「查看明文」是一次显式调用:通过 {@code UnmaskContext} 标记,持 {@code data:unmask} 权限才可执行,且每次都写审计。
 *
 * <p>依赖方向:依赖 security(判断是否有查看明文权限);被 audit 依赖。
 */
package com.shi.saas.framework.dataclass;
