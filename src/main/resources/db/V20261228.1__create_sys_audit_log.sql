-- 操作审计日志：管理操作的 before/after 变更记录（合规审计）。
-- 表结构对齐 sys_api_log / sys_error_log：雪花 ID 主键、审计五件套、jsonb 快照列、常用查询索引。

CREATE TABLE IF NOT EXISTS sys_audit_log
(
    id            BIGINT       NOT NULL,
    trace_id      VARCHAR(64),
    module        VARCHAR(64),
    action        VARCHAR(16)  NOT NULL,
    operation     VARCHAR(128),
    object_type   VARCHAR(64),
    object_id     VARCHAR(64),
    before_data   JSONB,
    after_data    JSONB,
    success       INT          NOT NULL DEFAULT 1,
    error_message VARCHAR(512),
    username      VARCHAR(64),
    user_id       BIGINT,
    client_ip     VARCHAR(64),
    user_agent    VARCHAR(512),
    create_by     BIGINT,
    create_time   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by     BIGINT,
    update_time   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted       INT          NOT NULL DEFAULT 0,
    CONSTRAINT pk_sys_audit_log PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_sys_audit_log_create_time ON sys_audit_log (create_time);
CREATE INDEX IF NOT EXISTS idx_sys_audit_log_user_time ON sys_audit_log (user_id, create_time);
CREATE INDEX IF NOT EXISTS idx_sys_audit_log_object ON sys_audit_log (object_type, object_id);
CREATE INDEX IF NOT EXISTS idx_sys_audit_log_trace_id ON sys_audit_log (trace_id);

COMMENT ON TABLE sys_audit_log IS '操作审计日志：管理操作的 before/after 变更记录（谁在什么时候把什么改成了什么）';
COMMENT ON COLUMN sys_audit_log.id IS '主键（雪花 ID）';
COMMENT ON COLUMN sys_audit_log.trace_id IS '链路 ID，关联 sys_api_log / sys_error_log';
COMMENT ON COLUMN sys_audit_log.module IS '业务模块名，来自 @AuditLog';
COMMENT ON COLUMN sys_audit_log.action IS '操作类型：CREATE / UPDATE / DELETE / KICK';
COMMENT ON COLUMN sys_audit_log.operation IS '操作描述，来自 @Operation(summary) 或 @AuditLog';
COMMENT ON COLUMN sys_audit_log.object_type IS '操作对象类型，如 SysUser';
COMMENT ON COLUMN sys_audit_log.object_id IS '操作对象主键；新增场景来自接口返回的主键';
COMMENT ON COLUMN sys_audit_log.before_data IS '变更前快照（jsonb）：update 只含变更字段、delete 为全量、create 为 NULL';
COMMENT ON COLUMN sys_audit_log.after_data IS '变更后快照（jsonb）：update 只含变更字段、create 为全量、delete 为 NULL';
COMMENT ON COLUMN sys_audit_log.success IS '结果：1 成功 / 0 失败；失败仅记安全类（403 越权 / 429 限流），与 sys_error_log 口径一致';
COMMENT ON COLUMN sys_audit_log.error_message IS '失败原因，成功为 NULL';
COMMENT ON COLUMN sys_audit_log.username IS '操作人用户名（JWT extra 解析冗余）';
COMMENT ON COLUMN sys_audit_log.user_id IS '操作人主键';
COMMENT ON COLUMN sys_audit_log.client_ip IS '操作来源 IP';
COMMENT ON COLUMN sys_audit_log.user_agent IS '终端信息';
COMMENT ON COLUMN sys_audit_log.create_by IS '创建人；审计场景即操作人';
COMMENT ON COLUMN sys_audit_log.create_time IS '创建时间';
COMMENT ON COLUMN sys_audit_log.update_by IS '更新人';
COMMENT ON COLUMN sys_audit_log.update_time IS '更新时间';
COMMENT ON COLUMN sys_audit_log.deleted IS '逻辑删除标记：0 未删 / 1 已删';
