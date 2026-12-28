-- 电邮模块：模板表 + 发送记录表。
-- sys_mail_template：模板存 DB（template_code 唯一），Thymeleaf StringTemplateResolver 直接渲染字符串；
--   params 声明该模板需要的参数（name/desc/required），发送时校验传入参数与之完全一致——
--   缺少必填或传入未声明的参数都拒绝，参数个数由「集合相等」天然保证。
-- sys_mail_record：每次发送一条记录，状态 PENDING / SENT / FAILED；失败可被重试任务捡走重发；
--   params 与 attachments 存 jsonb 快照（重发回放用），渲染后的正文不落库——按模板可随时重渲染，
--   避免大 HTML 反复膨胀表空间。

CREATE TABLE IF NOT EXISTS sys_mail_template
(
    id            BIGINT       NOT NULL,
    template_code VARCHAR(64)  NOT NULL,
    subject       VARCHAR(255) NOT NULL,
    content       TEXT         NOT NULL,
    content_type  INT          NOT NULL DEFAULT 1,
    params        JSONB,
    locale        VARCHAR(16)  NOT NULL DEFAULT '*',
    enabled       INT          NOT NULL DEFAULT 1,
    remark        VARCHAR(500),
    create_by     BIGINT,
    create_time   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by     BIGINT,
    update_time   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted       INT          NOT NULL DEFAULT 0,
    CONSTRAINT pk_sys_mail_template PRIMARY KEY (id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_mail_template_code ON sys_mail_template (template_code);
CREATE INDEX IF NOT EXISTS idx_mail_template_enabled ON sys_mail_template (enabled);

CREATE TABLE IF NOT EXISTS sys_mail_record
(
    id            BIGINT        NOT NULL,
    template_code VARCHAR(64)   NOT NULL,
    to_emails     VARCHAR(1024) NOT NULL,
    cc_emails     VARCHAR(1024),
    bcc_emails    VARCHAR(1024),
    subject       VARCHAR(255),
    params        JSONB,
    attachments   JSONB,
    status        INT           NOT NULL DEFAULT 0,
    fail_reason   VARCHAR(1024),
    retry_count   INT           NOT NULL DEFAULT 0,
    sent_time     TIMESTAMP,
    cost_ms       INT,
    create_by     BIGINT,
    create_time   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by     BIGINT,
    update_time   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted       INT           NOT NULL DEFAULT 0,
    CONSTRAINT pk_sys_mail_record PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_mail_record_status_time ON sys_mail_record (status, create_time);
CREATE INDEX IF NOT EXISTS idx_mail_record_code_time ON sys_mail_record (template_code, create_time);

COMMENT ON TABLE sys_mail_template IS '邮件模板：code 唯一，Thymeleaf 渲染 DB 字符串，params 声明参数契约';
COMMENT ON COLUMN sys_mail_template.template_code IS '业务代码，如 WELCOME / VERIFY_CODE，未删除行唯一';
COMMENT ON COLUMN sys_mail_template.subject IS '主题模板，模板变量写法与渲染前的内联标记补全见 MailAsyncSender.BARE_INLINE';
COMMENT ON COLUMN sys_mail_template.content IS '正文模板，Thymeleaf 语法，按 content_type 按 HTML 或纯文本发送';
COMMENT ON COLUMN sys_mail_template.content_type IS '正文类型：0 纯文本 / 1 HTML';
COMMENT ON COLUMN sys_mail_template.params IS '参数声明数组 [{"name":"username","desc":"用户名","required":true}]（jsonb）';
COMMENT ON COLUMN sys_mail_template.locale IS '语言标识，v1 预留不启用，* 表示不限';
COMMENT ON COLUMN sys_mail_template.enabled IS '是否启用：0 停用 / 1 启用，停用后拒绝发送';
COMMENT ON TABLE sys_mail_record IS '邮件发送记录：每次发送一条，失败可重试，params/attachments 为 jsonb 快照';
COMMENT ON COLUMN sys_mail_record.template_code IS '发送时使用的模板代码（冗余，便于按模板统计）';
COMMENT ON COLUMN sys_mail_record.to_emails IS '收件人，多个逗号分隔';
COMMENT ON COLUMN sys_mail_record.cc_emails IS '抄送，多个逗号分隔，可空';
COMMENT ON COLUMN sys_mail_record.bcc_emails IS '密送，多个逗号分隔，可空';
COMMENT ON COLUMN sys_mail_record.subject IS '渲染后的主题快照';
COMMENT ON COLUMN sys_mail_record.params IS '发送入参快照（jsonb），失败重发时回放';
COMMENT ON COLUMN sys_mail_record.attachments IS '附件引用快照 [{"name":"报价单.pdf","path":"/api/files/...","size":123}]（jsonb）';
COMMENT ON COLUMN sys_mail_record.status IS '发送状态：0 待发送 / 1 已发送 / 2 发送失败';
COMMENT ON COLUMN sys_mail_record.fail_reason IS '最近一次失败原因（SMTP 异常摘要），成功后清空';
COMMENT ON COLUMN sys_mail_record.retry_count IS '已被重试任务重新投递的次数';
COMMENT ON COLUMN sys_mail_record.sent_time IS '发送成功时间';
COMMENT ON COLUMN sys_mail_record.cost_ms IS '发送耗时（毫秒），含 SMTP 会话';
