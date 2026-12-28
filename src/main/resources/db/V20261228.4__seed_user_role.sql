-- 内置示例普通角色：与 RolePermission.ROLE_PERMISSIONS 的 user 条目配套，
-- 权限集为只读查询 + 邮件发送；fork 者按业务给自建角色登记，未登记角色无任何权限。
INSERT INTO sys_role (id, code, name, remark, deleted, create_by, create_time, update_by, update_time)
VALUES (2136027674122000003, 'user', '普通用户', '内置角色：只读查询与邮件发送，权限集见 RolePermission.ROLE_PERMISSIONS',
        0, NULL, TIMESTAMP '2026-12-28 00:00:00', NULL, TIMESTAMP '2026-12-28 00:00:00')
ON CONFLICT (id) DO NOTHING;
