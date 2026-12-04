package com.msjs.project.common.crypto;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 敏感字段加密 TypeHandler
 * 写入数据库时自动加密，查询返回时自动解密，业务层无感知。
 * 仅对显式标注 typeHandler 的字段生效（如户主身份证号、联系电话），不影响其它字符串字段。
 */
public class SensitiveStringTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType) throws SQLException {
        ps.setString(i, SensitiveDataCipher.getInstance().encrypt(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return SensitiveDataCipher.getInstance().decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return SensitiveDataCipher.getInstance().decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return SensitiveDataCipher.getInstance().decrypt(cs.getString(columnIndex));
    }
}
