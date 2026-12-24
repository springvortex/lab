-- 全量初始化快照（结构）。
--
-- 用途：整个库迁到新环境时，空库执行本目录脚本即可完整重建（结构 + 数据），无需手工导库。
-- 导出基准：2026-12-24 从运行库逐列核对，结构与注释以真实库为准。
--
-- 与常规变更脚本的三点不同：
--   1. 对象名不带 schema 前缀——实际建到哪个模式由 spring.flyway.schemas / default-schema 决定，
--      迁移新环境只改配置，不改脚本；
--   2. 幂等写法：CREATE TABLE / CREATE INDEX 带 IF NOT EXISTS。在已有同名表的库上重复执行为空操作
--      （快照脚本特例，常规变更脚本仍坚持「报错优于静默跳过」）；
--   3. flyway_schema_history 由 Flyway 自管，不进快照。

CREATE TABLE IF NOT EXISTS sys_user
(
    -- 主键，雪花 ID，由 MyBatis-Plus 生成，不依赖数据库序列
    id              bigint       NOT NULL,
    username        varchar(64)  NOT NULL,
    -- 密文，不存明文
    password        varchar(128) NOT NULL,
    nickname        varchar(64),
    real_name       varchar(64),
    phone           varchar(20),
    email           varchar(128),
    avatar          varchar(255),
    -- 0 未知 / 1 男 / 2 女
    gender          integer      NOT NULL DEFAULT 0,
    birthday        date,
    -- 0 禁用 / 1 启用 / 2 锁定
    status          integer      NOT NULL DEFAULT 1,
    dept_id         bigint,
    last_login_time timestamp,
    last_login_ip   varchar(64),
    remark          varchar(500),
    -- 0 未删 / 1 已删
    deleted         integer      NOT NULL DEFAULT 0,
    create_by       bigint,
    create_time     timestamp,
    update_by       bigint,
    update_time     timestamp,
    CONSTRAINT sys_user_pkey PRIMARY KEY (id)
);

-- 部分唯一索引：只约束未删除的行，删掉的用户不占登录名
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_user_username ON sys_user (username) WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_sys_user_dept ON sys_user (dept_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_user_status ON sys_user (status) WHERE deleted = 0;

COMMENT ON TABLE sys_user IS '系统用户表';
COMMENT ON COLUMN sys_user.id IS '主键，雪花 ID';
COMMENT ON COLUMN sys_user.username IS '登录名，唯一';
COMMENT ON COLUMN sys_user.password IS '密码密文，不存明文';
COMMENT ON COLUMN sys_user.nickname IS '昵称';
COMMENT ON COLUMN sys_user.real_name IS '真实姓名';
COMMENT ON COLUMN sys_user.phone IS '手机号';
COMMENT ON COLUMN sys_user.email IS '邮箱';
COMMENT ON COLUMN sys_user.avatar IS '头像地址';
COMMENT ON COLUMN sys_user.gender IS '性别：0 未知、1 男、2 女';
COMMENT ON COLUMN sys_user.birthday IS '生日';
COMMENT ON COLUMN sys_user.status IS '状态：0 禁用、1 启用、2 锁定';
COMMENT ON COLUMN sys_user.dept_id IS '所属部门主键';
COMMENT ON COLUMN sys_user.last_login_time IS '最后登录时间';
COMMENT ON COLUMN sys_user.last_login_ip IS '最后登录 IP';
COMMENT ON COLUMN sys_user.remark IS '备注';
COMMENT ON COLUMN sys_user.deleted IS '逻辑删除标记：0 未删除、1 已删除';
COMMENT ON COLUMN sys_user.create_by IS '创建人主键';
COMMENT ON COLUMN sys_user.create_time IS '创建时间';
COMMENT ON COLUMN sys_user.update_by IS '更新人主键';
COMMENT ON COLUMN sys_user.update_time IS '更新时间';
