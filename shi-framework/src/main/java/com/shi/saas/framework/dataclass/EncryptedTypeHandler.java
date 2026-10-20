package com.shi.saas.framework.dataclass;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 整列加密的 MyBatis 类型处理器:写入时加密、读取时解密。用法:
 * <pre>{@code
 * @TableName(value = "customer", autoResultMap = true)
 * class Customer {
 *     @TableField(typeHandler = EncryptedTypeHandler.class)
 *     private String idCardNo;
 * }
 * }</pre>
 * 密文列不能做模糊查询,精确查询需要盲索引(后续版本)。同一列里是否加密取决于行(例如"敏感参数"),
 * 这种情况请在服务里直接使用 {@link DataCipher}。
 */
@MappedTypes(String.class)
public class EncryptedTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType) throws SQLException {
        ps.setString(i, DataCipherHolder.require().encrypt(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return decrypt(cs.getString(columnIndex));
    }

    private static String decrypt(String stored) {
        if (!DataCipher.isEncrypted(stored)) {
            return stored;
        }
        return DataCipherHolder.require().decrypt(stored);
    }
}
