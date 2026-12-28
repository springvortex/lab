-- 内置示例普通角色：与 RolePermission.ROLE_PERMISSIONS 的 user 条目配套，
-- 权限集为只读查询 + 邮件发送；fork 者按业务给自建角色登记，未登记角色无任何权限。
-- id 不能与其它种子撞值（V20261226.1 的 sys_user_role 用过 ...0003）——雪花 ID 是全局唯一语义；
-- conflict target 用部分唯一索引的谓词形态：库里已存在同 code='user' 角色时幂等跳过，
-- 写 ON CONFLICT (id) 处理不了撞 uk_sys_role_code 的情况，迁移会直接失败。
INSERT INTO sys_role (id, code, name, remark, deleted, create_by, create_time, update_by, update_time)
VALUES (2136027674122000004, 'user', '普通用户', '内置角色：只读查询与邮件发送，权限集见 RolePermission.ROLE_PERMISSIONS',
        0, NULL, TIMESTAMP '2026-12-28 00:00:00', NULL, TIMESTAMP '2026-12-28 00:00:00')
ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;
