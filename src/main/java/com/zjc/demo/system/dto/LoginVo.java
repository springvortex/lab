package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 登录成功返回的登录态。
 *
 * <p>
 * token 是无状态 JWT（见 SaTokenAuthConfig），前端本地保存后按
 * {@code <tokenName>: <tokenValue>} 回传；服务端不存会话，登出由前端丢弃 token 完成。
 *
 * @param tokenName  token 请求头名
 * @param tokenValue token 本体（无状态 JWT）
 * @param userId     用户主键，便于前端本地展示
 * @author jiancai.zhong
 */
@Schema(description = "登录结果")
public record LoginVo(
        @Schema(description = "token 请求头名") String tokenName,
        @Schema(description = "token 值（无状态 JWT）") String tokenValue,
        @Schema(description = "用户主键") Long userId) {
}
