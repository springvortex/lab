package com.zjc.demo.common.util;

/**
 * LIKE 查询值的通配符转义：把值里的 {@code \ % _} 前面补反斜杠，
 * 防止用户输入的 {@code %} / {@code _} 被当作通配符——比如搜索 {@code 100%}
 * 会命中所有含 {@code 100} 的行，搜索 {@code _} 命中所有单字符行。
 *
 * <p>
 * PostgreSQL 的 LIKE 在未声明 {@code ESCAPE} 子句时默认以反斜杠为转义符，
 * 因此只转义值即可生效，不需要改写 SQL。转义只包住「用户输入的那段」，
 * 拼接 {@code %...%} 的包裹通配符在调用侧加，保持模糊匹配语义。
 *
 * @author jiancai.zhong
 */
public final class SqlLikeEscape {

    private SqlLikeEscape() {
    }

    /**
     * 转义 LIKE 值中的反斜杠、百分号与下划线。
     *
     * @param value 用户输入的查询值
     * @return 转义后的值；入参为 null 时原样返回 null
     */
    public static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' || c == '%' || c == '_') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
