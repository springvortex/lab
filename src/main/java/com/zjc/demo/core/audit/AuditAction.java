package com.zjc.demo.core.audit;

/**
 * 操作审计的动作类型。注解 {@code @AuditLog(action = ...)} 声明，切面按动作决定
 * 快照与 diff 的表达：UPDATE 记变更字段对，CREATE 记 after 全量，DELETE 记 before 全量，
 * KICK 只记动作不记快照。
 *
 * @author jiancai.zhong
 */
public enum AuditAction {

    /**
     * 新增：before_data 为 NULL，after_data 为创建后的脱敏全量快照。
     */
    CREATE,

    /**
     * 修改：before_data / after_data 只含发生变更的字段（同 key 对齐，即字段级 diff）。
     */
    UPDATE,

    /**
     * 删除（含逻辑删除）：before_data 为删除前的脱敏全量快照，after_data 为 NULL。
     */
    DELETE,

    /**
     * 强制动作（如踢人下线）：不改实体，before / after 均为 NULL，只记谁对谁做了什么。
     */
    KICK
}
