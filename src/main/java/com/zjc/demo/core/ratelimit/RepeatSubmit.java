package com.zjc.demo.core.ratelimit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 防重复提交注解：同一调用方在间隔内以「相同参数」重复调用同一接口时直接拒绝（400）。
 *
 * <p>
 * 判定键：调用方（用户主键 / 客户端 IP）+ 请求方法 + 路径 + 入参摘要（SHA-256）。
 * 适合提交类接口防手抖双击。计数在单机内存，重启清零、多实例各算各的。
 *
 * @author jiancai.zhong
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RepeatSubmit {

    /**
     * 防重间隔（秒）：窗口内相同调用方 + 相同参数视为重复。
     *
     * @return 间隔秒数
     */
    int intervalSeconds() default 5;

    /**
     * 重复提交的提示文案。
     *
     * @return 文案
     */
    String message() default "请求处理中，请勿重复提交";
}
