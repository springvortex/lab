package com.zjc.demo.core.config;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

/**
 * MyBatis-Plus 字段自动填充，维护创建 / 更新时间与创建 / 更新人。
 *
 * <p>
 * 生效要求「实体字段标 {@code @TableField(fill = ...)}」与「本处理器按字段名赋值」<b>成对出现</b>，
 * 少一边都静默不填。
 *
 * <p>
 * 操作人取当前登录态（Sa-Token）；异步线程与定时任务没有登录上下文，填充为空——
 * 业务表里操作人语义只属于 Web 请求线程，异步写入方（审计 / 邮件）自带自己的来源字段。
 *
 * @author jiancai.zhong
 */
@Component
public class MybatisPlusMetaObjectHandler implements MetaObjectHandler {

    /**
     * 插入时填充：两个时间都取当前时刻（同一条记录完全一致），操作人填当前登录用户。
     *
     * @param metaObject 当前插入实体的元数据对象
     */
    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        strictInsertFill(metaObject, "createTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updateTime", LocalDateTime.class, now);
        Long userId = currentUserId();
        if (userId != null) {
            strictInsertFill(metaObject, "createBy", Long.class, userId);
            strictInsertFill(metaObject, "updateBy", Long.class, userId);
        }
    }

    /**
     * 更新时填充：强制刷新更新时间与更新人。
     *
     * <p>
     * 这里不能用 {@code strictUpdateFill}——它遇到非空值会跳过，而更新时实体是从库里查出来的、
     * {@code updateTime} 必然非空，结果就是「更新时间」永远不变，且不报任何错；更新人同理。
     *
     * @param metaObject 当前更新实体的元数据对象
     */
    @Override
    public void updateFill(MetaObject metaObject) {
        if (metaObject.hasSetter("updateTime")) {
            metaObject.setValue("updateTime", LocalDateTime.now());
        }
        Long userId = currentUserId();
        if (userId != null && metaObject.hasSetter("updateBy")) {
            metaObject.setValue("updateBy", userId);
        }
    }

    /**
     * 当前登录用户主键：无登录态或无 Sa-Token 上下文（异步线程、定时任务）返回 null，
     * 调用方跳过填充。Sa-Token 在非 Web 线程直接抛上下文异常而非返回 null，必须整体兜住。
     *
     * @return 登录用户主键，未登录或非 Web 线程返回 null
     */
    private Long currentUserId() {
        // 先用 Spring 的请求上下文判空（零异常开销）：异步落库 / 定时任务高频写入，
        // 每条都走 Sa-Token 的上下文异常 catch 路径是无谓开销
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        try {
            Object loginId = StpUtil.getLoginIdDefaultNull();
            if (loginId == null) {
                return null;
            }
            return loginId instanceof Long id ? id : Long.valueOf(loginId.toString());
        } catch (Exception e) {
            // 非 Web 上下文（异步落库、定时任务）：操作人语义不适用，留空
            return null;
        }
    }
}
