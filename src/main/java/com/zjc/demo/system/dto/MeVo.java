package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 当前用户信息（{@code GET /api/sys/me} 的返回）。
 *
 * @param id          用户主键
 * @param username    登录名
 * @param nickname    昵称
 * @param roles       角色码列表
 * @param permissions 权限点合集（admin 返回 {@code *}）
 * @author jiancai.zhong
 */
@Schema(description = "当前登录用户信息")
public record MeVo(
        @Schema(description = "用户主键") Long id,
        @Schema(description = "登录名") String username,
        @Schema(description = "昵称") String nickname,
        @Schema(description = "角色码列表") List<String> roles,
        @Schema(description = "权限点合集，「*」表示全部") List<String> permissions) {
}
