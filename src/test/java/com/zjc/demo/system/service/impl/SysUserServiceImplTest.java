package com.zjc.demo.system.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SysUserServiceImpl} 纯单元测试，只覆盖关键字通配符转义。
 *
 * @author jiancai.zhong
 */
@DisplayName("LIKE 通配符转义")
class SysUserServiceImplTest {

    @Test
    @DisplayName("%、_、\\ 全部转义")
    void escapesWildcards() {
        assertThat(SysUserServiceImpl.escapeLike("a%b_c\\d")).isEqualTo("a\\%b\\_c\\\\d");
    }

    @Test
    @DisplayName("无通配符的原样返回")
    void plainKeywordUntouched() {
        assertThat(SysUserServiceImpl.escapeLike("zjc")).isEqualTo("zjc");
    }

    @Test
    @DisplayName("null 原样返回")
    void nullUntouched() {
        assertThat(SysUserServiceImpl.escapeLike(null)).isNull();
    }
}
