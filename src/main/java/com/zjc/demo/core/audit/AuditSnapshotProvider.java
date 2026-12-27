package com.zjc.demo.core.audit;

import java.util.Map;
import java.util.Set;

/**
 * 审计快照提供方：按对象类型 + 主键加载操作前后的实体快照。
 *
 * <p>
 * core 定义接口、system 提供实现（实现类要查业务表，不能反置于 core）；
 * 切面通过 {@code ObjectProvider} 注入，测试或未注册实现的环境降级为不记快照。
 * 实现返回的是未脱敏的原始字段 Map（键为属性名），password 剔除与手机号打码
 * 由切面统一处理，保证脱敏口径只有一处。
 *
 * @author jiancai.zhong
 */
public interface AuditSnapshotProvider {

    /**
     * 本实现支持的对象类型（与 {@code @AuditLog(objectType)} 的取值比对）。
     *
     * @return 支持的类型集合，如 [SysUser, SysRole]
     */
    Set<String> supportedObjectTypes();

    /**
     * 按主键加载实体并转属性 Map。已删除（逻辑删除后）的记录返回 {@code null}——
     * 恰好用于 DELETE 场景的 after 表达。
     *
     * @param objectType 对象类型
     * @param objectId   主键
     * @return 属性名 → 值的 Map；对象不存在返回 {@code null}
     */
    Map<String, Object> loadSnapshot(String objectType, Long objectId);
}
