-- ============================================================
-- 系统日志表：接口调用日志 + 报错日志
-- 两表以 trace_id 关联：同一次请求产生一条 api_log，失败且命中记录规则的再产生一条 error_log
-- ============================================================

CREATE TABLE IF NOT EXISTS sys_api_log
(
    -- 主键，雪花 ID，由 MyBatis-Plus 生成，不依赖数据库序列
    id              bigint        NOT NULL,
    -- 链路追踪 ID，与 sys_error_log 同请求同值，靠它关联
    trace_id        varchar(64),
    -- 模块名，从 controller 包名推导（system / jasypt）
    module          varchar(64),
    -- 操作描述，取 @Operation(summary)，无注解用「类名.方法名」兜底
    operation       varchar(128),
    request_uri     varchar(256)  NOT NULL,
    request_method  varchar(16)   NOT NULL,
    -- 原始 query string，超长截断
    request_query   varchar(1024),
    -- 请求头，Authorization / Cookie 等敏感头打码后全量记录
    request_headers jsonb,
    -- 请求体，脱敏 + 超 8KB 截断
    request_body    jsonb,
    -- 响应体，脱敏 + 超 8KB 截断
    response_body   jsonb,
    -- HTTP 状态码
    http_status     integer       NOT NULL,
    -- 响应体业务 code，与本仓库 code = HTTP 的约定一致；异常路径拿不到响应体时为空
    biz_code        integer,
    -- 请求是否成功
    success         boolean       NOT NULL DEFAULT true,
    client_ip       varchar(64),
    user_agent      varchar(512),
    -- 耗时毫秒；未进切面的请求（如拦截器 401）为空
    cost_ms         integer,
    user_id         bigint,
    username        varchar(64),
    -- 请求到达时间：日志异步落库有排队延迟，统计与排障以本字段为准，语义区别于 create_time（入库时间）
    request_time    timestamp     NOT NULL,
    -- 0 未删 / 1 已删
    deleted         integer       NOT NULL DEFAULT 0,
    create_by       bigint,
    create_time     timestamp,
    update_by       bigint,
    update_time     timestamp,
    CONSTRAINT sys_api_log_pkey PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_sys_api_log_trace ON sys_api_log (trace_id);
CREATE INDEX IF NOT EXISTS idx_sys_api_log_time  ON sys_api_log (request_time);
CREATE INDEX IF NOT EXISTS idx_sys_api_log_uri   ON sys_api_log (request_uri, request_time);
CREATE INDEX IF NOT EXISTS idx_sys_api_log_user  ON sys_api_log (user_id, request_time);

COMMENT ON TABLE sys_api_log IS '接口调用日志表';
COMMENT ON COLUMN sys_api_log.id IS '主键，雪花 ID';
COMMENT ON COLUMN sys_api_log.trace_id IS '链路追踪 ID，与 sys_error_log 同请求同值';
COMMENT ON COLUMN sys_api_log.module IS '模块名，controller 包名推导';
COMMENT ON COLUMN sys_api_log.operation IS '操作描述，@Operation(summary) 或类名.方法名';
COMMENT ON COLUMN sys_api_log.request_uri IS '请求路径';
COMMENT ON COLUMN sys_api_log.request_method IS 'HTTP 方法';
COMMENT ON COLUMN sys_api_log.request_query IS '原始 query string，超长截断';
COMMENT ON COLUMN sys_api_log.request_headers IS '请求头 JSON，敏感头打码';
COMMENT ON COLUMN sys_api_log.request_body IS '请求体 JSON，脱敏后存储';
COMMENT ON COLUMN sys_api_log.response_body IS '响应体 JSON，脱敏后存储';
COMMENT ON COLUMN sys_api_log.http_status IS 'HTTP 状态码';
COMMENT ON COLUMN sys_api_log.biz_code IS '响应体业务 code';
COMMENT ON COLUMN sys_api_log.success IS '请求是否成功';
COMMENT ON COLUMN sys_api_log.client_ip IS '客户端 IP';
COMMENT ON COLUMN sys_api_log.user_agent IS 'User-Agent';
COMMENT ON COLUMN sys_api_log.cost_ms IS '耗时毫秒';
COMMENT ON COLUMN sys_api_log.user_id IS '操作人主键，未登录为空';
COMMENT ON COLUMN sys_api_log.username IS '操作人登录名，JWT extra 冗余';
COMMENT ON COLUMN sys_api_log.request_time IS '请求到达时间';
COMMENT ON COLUMN sys_api_log.deleted IS '逻辑删除：0 未删 / 1 已删';
COMMENT ON COLUMN sys_api_log.create_by IS '创建人，即操作人 user_id';
COMMENT ON COLUMN sys_api_log.create_time IS '创建时间，应用填充';
COMMENT ON COLUMN sys_api_log.update_by IS '更新人';
COMMENT ON COLUMN sys_api_log.update_time IS '更新时间，应用填充';

CREATE TABLE IF NOT EXISTS sys_error_log
(
    -- 主键，雪花 ID
    id             bigint         NOT NULL,
    -- 链路追踪 ID，与 sys_api_log 同请求同值
    trace_id       varchar(64),
    module         varchar(64),
    operation      varchar(128),
    request_uri    varchar(256),
    request_method varchar(16),
    client_ip      varchar(64),
    user_id        bigint,
    username       varchar(64),
    -- 报错来源：SYSTEM 未预期异常与 5xx / SECURITY 有安全价值的业务失败（403、429）
    error_source   varchar(16)    NOT NULL,
    -- 异常类全限定名，TOP 错误统计的聚合维度
    error_type     varchar(128)   NOT NULL,
    -- 错误码：BusinessException 的 code，非业务异常为 500
    error_code     integer,
    http_status    integer        NOT NULL,
    -- 异常消息，超长截断
    error_message  varchar(2048),
    -- 完整堆栈，只进库不进响应
    stack_trace    text,
    -- 出入参快照：脱敏 + 截断，复现用
    request_params jsonb,
    -- 主机 / IP / 线程，多实例排障
    server_info    jsonb,
    -- 异常发生时间（语义同 request_time）
    error_time     timestamp      NOT NULL,
    -- 0 未删 / 1 已删
    deleted        integer        NOT NULL DEFAULT 0,
    create_by      bigint,
    create_time    timestamp,
    update_by      bigint,
    update_time    timestamp,
    CONSTRAINT sys_error_log_pkey PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_sys_error_log_trace  ON sys_error_log (trace_id);
CREATE INDEX IF NOT EXISTS idx_sys_error_log_time   ON sys_error_log (error_time);
-- TOP 错误统计：按异常类型 / 状态码 + 时间段聚合
CREATE INDEX IF NOT EXISTS idx_sys_error_log_type   ON sys_error_log (error_type, error_time);
CREATE INDEX IF NOT EXISTS idx_sys_error_log_status ON sys_error_log (http_status, error_time);

COMMENT ON TABLE sys_error_log IS '报错日志表';
COMMENT ON COLUMN sys_error_log.id IS '主键，雪花 ID';
COMMENT ON COLUMN sys_error_log.trace_id IS '链路追踪 ID，与 sys_api_log 同请求同值';
COMMENT ON COLUMN sys_error_log.module IS '模块名，controller 包名推导';
COMMENT ON COLUMN sys_error_log.operation IS '操作描述，@Operation(summary) 或类名.方法名';
COMMENT ON COLUMN sys_error_log.request_uri IS '请求路径';
COMMENT ON COLUMN sys_error_log.request_method IS 'HTTP 方法';
COMMENT ON COLUMN sys_error_log.client_ip IS '客户端 IP';
COMMENT ON COLUMN sys_error_log.user_id IS '操作人主键';
COMMENT ON COLUMN sys_error_log.username IS '操作人登录名';
COMMENT ON COLUMN sys_error_log.error_source IS '报错来源：SYSTEM 未预期异常与 5xx / SECURITY 有安全价值的业务失败';
COMMENT ON COLUMN sys_error_log.error_type IS '异常类全限定名，TOP 错误统计聚合维度';
COMMENT ON COLUMN sys_error_log.error_code IS '错误码，业务 code 或 500';
COMMENT ON COLUMN sys_error_log.http_status IS 'HTTP 状态码';
COMMENT ON COLUMN sys_error_log.error_message IS '异常消息，超长截断';
COMMENT ON COLUMN sys_error_log.stack_trace IS '完整堆栈，只进库不进响应';
COMMENT ON COLUMN sys_error_log.request_params IS '出入参快照 JSON，脱敏后存储';
COMMENT ON COLUMN sys_error_log.server_info IS '主机与线程信息 JSON，多实例排障';
COMMENT ON COLUMN sys_error_log.error_time IS '异常发生时间';
COMMENT ON COLUMN sys_error_log.deleted IS '逻辑删除：0 未删 / 1 已删';
COMMENT ON COLUMN sys_error_log.create_by IS '创建人，即操作人 user_id';
COMMENT ON COLUMN sys_error_log.create_time IS '创建时间，应用填充';
COMMENT ON COLUMN sys_error_log.update_by IS '更新人';
COMMENT ON COLUMN sys_error_log.update_time IS '更新时间，应用填充';
