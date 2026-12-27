package com.zjc.demo.system.service;

import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.LoginDto;
import com.zjc.demo.system.dto.LoginVo;

/**
 * 登录业务服务：从 Controller 拆出的认证主流程（锁定校验、密码匹配、
 * 时序抹平、登录信息刷新与 token 签发）。
 *
 * <p>
 * 失败锁定按登录名与客户端 IP 两个维度在内存里计数（见 LoginAttemptService）：
 * 登录名连续失败 5 次锁 15 分钟，IP 窗口内失败过多则限流，均与
 * {@code UserStatus.LOCKED} 的手工锁号互不影响。用户不存在与密码错误返回
 * 同一提示防枚举，用户不存在时对假密文跑一次 matches 抹平时序差异。
 *
 * @author jiancai.zhong
 */
public interface AuthService {

    /**
     * 登录：校验密码、刷新最近登录信息并签发 JWT 登录态（Mixin 模式，
     * 会话落 Redis，可踢下线）。
     *
     * @param loginDto 登录入参
     * @param clientIp 客户端 IP（Controller 从请求解析，用于刷 last_login_ip 与 IP 维度限流）
     * @return 登录态：token 请求头名、token 值与用户主键
     * @throws BusinessException IP 被限流或锁定期内抛 429；账号密码不符抛 401；状态非启用抛 403
     */
    LoginVo login(LoginDto loginDto, String clientIp);
}
