package com.zjc.demo.core.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link RepeatSubmit} 切面：同一调用方在间隔内以相同参数重复调用同一接口时抛 400。
 *
 * <p>
 * 判定键 = 调用方（用户主键优先，退客户端 IP）+ 请求方法 + 路径 + 入参摘要。
 * 入参先做 JSON 序列化（{@link MultipartFile} 退化为文件名 + 大小，请求 / 响应对象只记类名），
 * 再 SHA-256 成 64 位定长十六进制——参数体可大，键恒定。缓存 {@code putIfAbsent}
 * 命中即视为重复，窗口到期自然放行；业务抛异常时撤销本次标记，允许立即重试。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Aspect
@Component
public class RepeatSubmitAspect {

    /**
     * 提交标记缓存池：key = 间隔秒数，value 为该间隔配置的缓存（值恒为 TRUE，仅用作 TTL 载体）。
     */
    private final ConcurrentHashMap<Integer, Cache<String, Boolean>> submitMarks = new ConcurrentHashMap<>();

    /**
     * JSON 序列化：入参摘要生成。与 WebLogAspect 共用 Boot 的统一 JsonMapper 配置。
     */
    private final JsonMapper jsonMapper;

    /**
     * 构造注入。
     *
     * @param jsonMapper Boot 统一配置的 JsonMapper
     */
    public RepeatSubmitAspect(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 环绕增强：同键窗口内二次进入抛 400。
     *
     * @param joinPoint    连接点
     * @param repeatSubmit 注解配置
     * @return 目标方法返回值
     * @throws Throwable 目标方法异常
     */
    @Around("@annotation(repeatSubmit)")
    public Object around(ProceedingJoinPoint joinPoint, RepeatSubmit repeatSubmit) throws Throwable {
        Cache<String, Boolean> marks = marksOf(repeatSubmit);
        String markKey = resolveMarkKey(joinPoint);
        if (marks.asMap().putIfAbsent(markKey, Boolean.TRUE) != null) {
            log.info("防重复提交拦截: key={}", markKey);
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), repeatSubmit.message());
        }
        try {
            return joinPoint.proceed();
        } catch (Throwable e) {
            // 业务失败不算提交成功，立即放行重试；窗口本身仍由 TTL 管理
            marks.asMap().remove(markKey);
            throw e;
        }
    }

    /**
     * 取（或建）当前注解对应的提交标记缓存。
     *
     * @param repeatSubmit 注解配置
     * @return 标记缓存
     */
    private Cache<String, Boolean> marksOf(RepeatSubmit repeatSubmit) {
        return submitMarks.computeIfAbsent(repeatSubmit.intervalSeconds(),
                interval -> Caffeine.newBuilder()
                        .expireAfterWrite(Duration.ofSeconds(interval))
                        .maximumSize(100_000)
                        .build());
    }

    /**
     * 组装判定键：调用方 + 方法 + 路径 + 入参摘要，键超长风险由 SHA-256 定长兜底。
     * 调用方解析带上下文防御：非 Web 场景（定时任务、单元测试）统一落 {@code no-http} 桶。
     *
     * @param joinPoint 连接点
     * @return 判定键
     */
    private String resolveMarkKey(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String caller = safeIsLogin() ? "user:" + safeUserId() : "ip:" + resolveIp();
        String argsDigest = digest(joinPoint.getArgs());
        return caller + "|" + signature.getDeclaringType().getSimpleName() + "." + signature.getName()
                + "|" + argsDigest;
    }

    /**
     * Sa-Token 上下文的登录判断，上下文缺失（非 Web 场景）返回未登录。
     *
     * @return 已登录返回 {@code true}
     */
    private boolean safeIsLogin() {
        try {
            return CurrentUser.isLogin();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Sa-Token 上下文的用户主键读取，仅在 {@link #safeIsLogin()} 为 {@code true} 后调用。
     *
     * @return 用户主键
     */
    private Long safeUserId() {
        try {
            return CurrentUser.id();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 入参摘要：序列化后 SHA-256；算法缺失（理论不可达）退化为原文哈希保底。
     *
     * @param args 入参数组
     * @return 64 位十六进制摘要
     */
    private String digest(Object[] args) {
        String json = serializeArgs(args);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(json.hashCode());
        }
    }

    /**
     * 入参序列化：{@link MultipartFile} 退化为文件名 + 大小，请求 / 响应对象只记类名，
     * 其余走 JSON；整体失败退化为位置 + 类型名序列，保证键生成永不抛异常。
     *
     * @param args 入参数组
     * @return 序列化文本
     */
    private String serializeArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(serializeArg(args[i], i));
        }
        return sb.append("]").toString();
    }

    /**
     * 单个入参序列化。
     *
     * @param arg   入参值
     * @param index 位置，退化兜底时用
     * @return 序列化文本片段
     */
    private String serializeArg(Object arg, int index) {
        if (arg == null) {
            return "null";
        }
        if (arg instanceof MultipartFile file) {
            return "{\"file\":\"" + file.getOriginalFilename() + "\",\"size\":" + file.getSize() + "}";
        }
        if (arg instanceof HttpServletRequest || arg instanceof HttpServletResponse) {
            return "\"" + arg.getClass().getSimpleName() + "\"";
        }
        try {
            return jsonMapper.writeValueAsString(arg);
        } catch (Exception e) {
            return "{\"arg" + index + "\":\"" + arg.getClass().getSimpleName() + "\"}";
        }
    }

    /**
     * 当前客户端 IP，非 HTTP 场景返回 {@code unknown}；转发场景与 CurrentUser 同口径（XFF 优先）。
     *
     * @return 客户端 IP
     */
    private String resolveIp() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? CurrentUser.clientIp(attrs.getRequest()) : "unknown";
    }
}
