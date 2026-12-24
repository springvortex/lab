package com.zjc.demo.core.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

/**
 * {@link RateLimitAspect} 与 {@link RepeatSubmitAspect} 的行为单测：不起 Spring 容器，
 * 用 {@link AspectJProxyFactory} 直接织入切面验证计数与防重语义。
 *
 * @author jiancai.zhong
 */
@DisplayName("限流与防重复提交切面")
class RateLimitRepeatSubmitTest {

    /** JSON 序列化器：与 Boot 统一配置解耦，测试里独立构造 */
    private final tools.jackson.databind.json.JsonMapper jsonMapper =
            tools.jackson.databind.json.JsonMapper.builder().build();

    @Test
    @DisplayName("限流：窗口内达到 max 放行，第 max+1 次抛 429")
    void rateLimitRejectsBeyondMax() {
        Target target = proxy(new Target(), new RateLimitAspect());

        assertThat(target.rateLimited().getSuccess()).isTrue();
        assertThat(target.rateLimited().getSuccess()).isTrue();
        assertThatThrownBy(target::rateLimited)
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ApiResponseConstant.TOO_MANY_REQUESTS.code()));
    }

    @Test
    @DisplayName("限流：显式 name 相同的两个方法共享计数池")
    void rateLimitSharesPoolByName() {
        Target target = proxy(new Target(), new RateLimitAspect());

        assertThat(target.namedOne().getSuccess()).isTrue();
        // namedTwo 与 namedOne 同 name 同窗口：额度被第一个方法消耗
        assertThat(target.namedTwo().getSuccess()).isTrue();
        assertThatThrownBy(target::namedOne)
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("防重：同参数间隔内二次提交抛 400，不同参数放行")
    void repeatSubmitRejectsSameArgs() {
        Target target = proxy(new Target(), new RepeatSubmitAspect(jsonMapper));

        assertThat(target.submit("same").getSuccess()).isTrue();
        assertThatThrownBy(() -> target.submit("same"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getMessage()).isEqualTo("请求处理中，请勿重复提交"));
        // 不同参数是新键，放行
        assertThat(target.submit("other").getSuccess()).isTrue();
    }

    @Test
    @DisplayName("防重：业务抛异常撤销标记，可立即重试")
    void repeatSubmitReleasesOnFailure() {
        Target target = proxy(new Target(), new RepeatSubmitAspect(jsonMapper));

        assertThatThrownBy(() -> target.submitThenFail("boom"))
                .isInstanceOf(IllegalStateException.class);
        // 异常路径撤销了提交标记，重试直接放行并同样抛业务异常
        assertThatThrownBy(() -> target.submitThenFail("boom"))
                .isInstanceOf(IllegalStateException.class);
    }

    /**
     * 用 AspectJProxyFactory 把切面织入目标，得到走 AOP 链的代理。
     *
     * @param target 目标对象
     * @param aspect 切面实例
     * @return 已织入切面的代理
     */
    private Target proxy(Target target, Object aspect) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(aspect);
        return factory.getProxy();
    }

    /**
     * 被注解的目标 Bean：注解取值见各方法。
     */
    static class Target {

        /**
         * 全局维度限流，额度 2。
         *
         * @return 固定成功响应
         */
        @RateLimit(dimension = RateLimit.Dimension.GLOBAL, max = 2, windowSeconds = 60)
        com.zjc.demo.common.web.ApiResponse<Void> rateLimited() {
            return com.zjc.demo.common.web.ApiResponse.success();
        }

        /**
         * 显式命名额度 2（与 {@link #namedTwo()} 共享计数池）。
         *
         * @return 固定成功响应
         */
        @RateLimit(name = "shared-pool", dimension = RateLimit.Dimension.GLOBAL, max = 2, windowSeconds = 60)
        com.zjc.demo.common.web.ApiResponse<Void> namedOne() {
            return com.zjc.demo.common.web.ApiResponse.success();
        }

        /**
         * 与 {@link #namedOne()} 同名共享池。
         *
         * @return 固定成功响应
         */
        @RateLimit(name = "shared-pool", dimension = RateLimit.Dimension.GLOBAL, max = 2, windowSeconds = 60)
        com.zjc.demo.common.web.ApiResponse<Void> namedTwo() {
            return com.zjc.demo.common.web.ApiResponse.success();
        }

        /**
         * 防重复提交：同参数 5 秒窗口内只允许一次。
         *
         * @param payload 请求参数，参与判定键
         * @return 固定成功响应
         */
        @RepeatSubmit(intervalSeconds = 5)
        com.zjc.demo.common.web.ApiResponse<Void> submit(String payload) {
            return com.zjc.demo.common.web.ApiResponse.success();
        }

        /**
         * 防重复提交 + 业务必失败：验证异常撤销标记。
         *
         * @param payload 请求参数
         * @return 永不返回
         */
        @RepeatSubmit(intervalSeconds = 5)
        com.zjc.demo.common.web.ApiResponse<Void> submitThenFail(String payload) {
            throw new IllegalStateException("business failed");
        }
    }
}
