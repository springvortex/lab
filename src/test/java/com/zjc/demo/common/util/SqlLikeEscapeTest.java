package com.zjc.demo.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SqlLikeEscape} 的通配符转义语义守卫：转义后的值在 PostgreSQL 默认
 * LIKE（反斜杠转义符）下按字面匹配，用户输入的 % / _ 不再注入通配符语义。
 *
 * @author jiancai.zhong
 */
@DisplayName("LIKE 通配符转义")
class SqlLikeEscapeTest {

    /**
     * 三类通配符字符（含转义符本身）都要前置反斜杠。
     */
    @Test
    @DisplayName("% / _ / \\\\ 前补反斜杠")
    void escapesWildcardsAndBackslash() {
        assertThat(SqlLikeEscape.escape("100%")).isEqualTo("100\\%");
        assertThat(SqlLikeEscape.escape("a_b")).isEqualTo("a\\_b");
        assertThat(SqlLikeEscape.escape("a\\b")).isEqualTo("a\\\\b");
        assertThat(SqlLikeEscape.escape("%_\\")).isEqualTo("\\%\\_\\\\");
    }

    /**
     * 无特殊字符的值原样返回，null / 空串不炸。
     */
    @Test
    @DisplayName("无特殊字符原样返回，null / 空串安全")
    void plainValueAndNullSafe() {
        assertThat(SqlLikeEscape.escape("zhangsan")).isEqualTo("zhangsan");
        assertThat(SqlLikeEscape.escape("")).isEmpty();
        assertThat(SqlLikeEscape.escape(null)).isNull();
    }
}
