-- 电邮模板唯一索引改部分唯一索引：与 sys_user (username) / sys_role (code) 同口径，
-- 逻辑删除后允许同 code 重建；未改前逻辑删除行仍占唯一索引，同 code 新建必撞 409。
DROP INDEX IF EXISTS uk_mail_template_code;
CREATE UNIQUE INDEX IF NOT EXISTS uk_mail_template_code ON sys_mail_template (template_code) WHERE deleted = 0;
