package com.shi.saas.framework.dataclass;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据加密密钥(shi.data.*)。密钥只来自环境变量或不入库的本地配置,不写进仓库:
 * <pre>
 * SHI_DATA_KEYS_V1=&lt;32 字节随机数的 Base64&gt;   # 生成:openssl rand -base64 32
 * SHI_DATA_ACTIVE_KEY=v1
 * </pre>
 * 密文里带密钥 ID,所以可以并存多个密钥:新增 v2 并把 active-key 改为 v2,旧数据仍能用 v1 解密。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "shi.data")
public class DataClassProperties {

    /** 密钥 ID → Base64 编码的 32 字节(AES-256)密钥。ID 只能含字母、数字、下划线、连字符,至多 16 位。 */
    private Map<String, String> keys = new LinkedHashMap<>();

    /** 用于加密新数据的密钥 ID。只配置了一个密钥时可省略。 */
    private String activeKey;
}
