package com.zjc.demo.system.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.zjc.demo.common.util.SqlLikeEscape;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 用户搜索链路的通配符转义（实现已统一到 {@link SqlLikeEscape}，保留用例守卫链路行为）。
 *
 * @author jiancai.zhong
 */
@DisplayName("LIKE 通配符转义")
class SysUserServiceImplTest {

    @Test
    @DisplayName("%、_、\\ 全部转义")
    void escapesWildcards() {
        assertThat(SqlLikeEscape.escape("a%b_c\\d")).isEqualTo("a\\%b\\_c\\\\d");
    }

    @Test
    @DisplayName("无通配符的原样返回")
    void plainKeywordUntouched() {
        assertThat(SqlLikeEscape.escape("zjc")).isEqualTo("zjc");
    }

    @Test
    @DisplayName("null 原样返回")
    void nullUntouched() {
        assertThat(SqlLikeEscape.escape(null)).isNull();
    }
}
