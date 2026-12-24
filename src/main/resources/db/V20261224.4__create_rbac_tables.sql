-- RBAC 最小集：角色表 + 用户-角色绑定表。
--
-- 设计取舍：权限点不入库。角色 → 权限点的映射由常量类 RolePermission 承载（内置 admin = 全部权限），
-- 满足「最小 RBAC + 权限点注解」的诉求；fork 项目要改成表驱动时，再加 sys_role_permission 表并改写
-- PermissionInterceptor 的取数即可，注解与接口零改动。
--
-- 幂等写法说明（与 V20261224.3 同因）：本目录脚本在接入 Flyway 前已对运行库预执行验证，
-- 重复执行必须为空操作，Flyway 启动后正常记录 history 并接管。

CREATE TABLE IF NOT EXISTS sys_role
(
    -- 主键，雪花 ID，由 MyBatis-Plus 生成，不依赖数据库序列
    id          bigint       NOT NULL,
    -- 角色码，代码里按它做权限映射，改码要同步 RolePermission
    code        varchar(64)  NOT NULL,
    name        varchar(64)  NOT NULL,
    remark      varchar(500),
    -- 0 未删 / 1 已删
    deleted     integer      NOT NULL DEFAULT 0,
    create_by   bigint,
    create_time timestamp,
    update_by   bigint,
    update_time timestamp,
    CONSTRAINT sys_role_pkey PRIMARY KEY (id)
);

-- 部分唯一索引：只约束未删除的行，删掉的角色不占角色码
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_role_code ON sys_role (code) WHERE deleted = 0;

COMMENT ON TABLE sys_role IS '系统角色表';
COMMENT ON COLUMN sys_role.id IS '主键，雪花 ID';
COMMENT ON COLUMN sys_role.code IS '角色码，未删除行唯一，代码按它映射权限点';
COMMENT ON COLUMN sys_role.name IS '角色名称';
COMMENT ON COLUMN sys_role.remark IS '备注';
COMMENT ON COLUMN sys_role.deleted IS '逻辑删除标记：0 未删除、1 已删除';
COMMENT ON COLUMN sys_role.create_by IS '创建人主键';
COMMENT ON COLUMN sys_role.create_time IS '创建时间';
COMMENT ON COLUMN sys_role.update_by IS '更新人主键';
COMMENT ON COLUMN sys_role.update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS sys_user_role
(
    id          bigint      NOT NULL,
    user_id     bigint      NOT NULL,
    role_id     bigint      NOT NULL,
    -- 0 未删 / 1 已删
    deleted     integer     NOT NULL DEFAULT 0,
    create_by   bigint,
    create_time timestamp,
    update_by   bigint,
    update_time timestamp,
    CONSTRAINT sys_user_role_pkey PRIMARY KEY (id)
);

-- 部分唯一索引：同一用户同一角色只绑一次，解绑（逻辑删除）后可重新绑定
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_user_role ON sys_user_role (user_id, role_id) WHERE deleted = 0;

-- 绑定表的行数远小于用户数，但按 user_id 查角色是每个鉴权请求的必经路径，索引必建
CREATE INDEX IF NOT EXISTS idx_sys_user_role_user ON sys_user_role (user_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_user_role_role ON sys_user_role (role_id) WHERE deleted = 0;

COMMENT ON TABLE sys_user_role IS '用户角色绑定表';
COMMENT ON COLUMN sys_user_role.id IS '主键，雪花 ID';
COMMENT ON COLUMN sys_user_role.user_id IS '用户主键，sys_user.id';
COMMENT ON COLUMN sys_user_role.role_id IS '角色主键，sys_role.id';
COMMENT ON COLUMN sys_user_role.deleted IS '逻辑删除标记：0 未删除、1 已删除';
COMMENT ON COLUMN sys_user_role.create_by IS '创建人主键';
COMMENT ON COLUMN sys_user_role.create_time IS '创建时间';
COMMENT ON COLUMN sys_user_role.update_by IS '更新人主键';
COMMENT ON COLUMN sys_user_role.update_time IS '更新时间';

-- 初始数据：内置 admin 角色，并把快照里的初始用户绑定为 admin。
-- ON CONFLICT DO NOTHING：支持预执行与 Flyway 接管两次执行（原因见文件头）。
INSERT INTO sys_role (id, code, name, remark, deleted, create_by, create_time, update_by, update_time)
VALUES (2136027674122000001, 'admin', '超级管理员', '内置角色：拥有全部权限点，改码需同步 RolePermission',
        0, NULL, TIMESTAMP '2026-12-24 00:00:00', NULL, TIMESTAMP '2026-12-24 00:00:00')
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_user_role (id, user_id, role_id, deleted, create_by, create_time, update_by, update_time)
VALUES (2136027674122000002, 2136027674121019394, 2136027674122000001,
        0, NULL, TIMESTAMP '2026-12-24 00:00:00', NULL, TIMESTAMP '2026-12-24 00:00:00')
ON CONFLICT (id) DO NOTHING;
