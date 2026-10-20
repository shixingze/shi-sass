package com.shi.saas.framework.dataclass;

/**
 * MyBatis 的类型处理器由 MyBatis 自己实例化,拿不到 Spring Bean,所以用一个静态入口把启动时构造好的
 * {@link DataCipher} 交给它。业务代码请直接注入 {@link DataCipher},不要用这个类。
 */
public final class DataCipherHolder {

    private static volatile DataCipher cipher;

    private DataCipherHolder() {
    }

    static void set(DataCipher value) {
        cipher = value;
    }

    static DataCipher require() {
        DataCipher current = cipher;
        if (current == null || !current.configured()) {
            throw new IllegalStateException("未配置数据加密密钥(shi.data.keys / SHI_DATA_KEYS_<ID>),无法处理加密列");
        }
        return current;
    }
}
