package com.zjc.demo.core.typehandler;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * PostgreSQL jsonb 列的 TypeHandler：实体侧以 JSON 字符串承载，写入时用
 * {@code setObject(Types.OTHER)} 让 pgjdbc 以「类型未指定」方式发送字符串，
 * 由服务端按目标列的 jsonb 类型接收。
 *
 * <p>
 * 不用 MyBatis-Plus 自带的 {@code JacksonTypeHandler}——它走 {@code setString}，
 * pgjdbc 默认按 varchar 发送，会撞上 jsonb 的类型校验（{@code column is of type jsonb
 * but expression is of type character varying}）；也不把 JDBC URL 改成全局
 * {@code stringtype=unspecified}——那会影响所有字符串参数，掩盖其他列的类型错误。
 * 本实现只对显式登记了本 handler 的列生效，且不依赖 pgjdbc 的编译期 API
 * （驱动是 runtime scope，TypeHandler 引用 {@code PGobject} 会编译不过）。
 *
 * <p>
 * 使用方式：实体字段声明为 {@code String}，列上标
 * {@code @TableField(typeHandler = PgJsonbTypeHandler.class)}，实体类标
 * {@code @TableName(autoResultMap = true)}。
 *
 * @author jiancai.zhong
 */
public class PgJsonbTypeHandler extends BaseTypeHandler<String> {

    /**
     * 把 JSON 字符串按「类型未指定」写入，jsonb 列由服务端完成类型转换。
     *
     * @param ps        预编译语句
     * @param i         参数序号
     * @param parameter JSON 字符串
     * @param jdbcType  JDBC 类型（登记的 handler 未指定，走 {@code null} 分支也不会用到）
     * @throws SQLException 数据库访问失败
     */
    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        // Types.OTHER 即「类型未指定」，pgjdbc 对字符串参数会按目标列类型转译，jsonb 由此正常写入
        ps.setObject(i, parameter, Types.OTHER);
    }

    /**
     * jsonb 读回为 JSON 文本，原样透传。
     *
     * @param rs        结果集
     * @param columnName 列名
     * @return JSON 字符串，列为 null 时返回 null
     * @throws SQLException 数据库访问失败
     */
    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    /**
     * jsonb 读回为 JSON 文本，原样透传。
     *
     * @param rs          结果集
     * @param columnIndex 列序号
     * @return JSON 字符串，列为 null 时返回 null
     * @throws SQLException 数据库访问失败
     */
    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    /**
     * 存储过程出参读回，原样透传。
     *
     * @param cs          存储过程语句
     * @param columnIndex 列序号
     * @return JSON 字符串
     * @throws SQLException 数据库访问失败
     */
    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
