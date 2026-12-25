-- 内置默认管理员：账号 admin，初始密码 admin@2026（README「默认账号」小节有改密指引）。
--
-- 为什么单独一个迁移而不是改 V20261224.2 的种子：该脚本已在既有环境应用，Flyway 校验
-- checksum，历史脚本不可改；新增账号只能走新迁移。
--
-- 幂等写法说明（与 V20261224.3/.4 同因）：本目录脚本在接入 Flyway 前已对运行库预执行验证，
-- 重复执行必须为空操作，Flyway 启动后正常记录 history 并接管。
-- uk_sys_user_username 是部分唯一索引 (username) WHERE deleted = 0，冲突目标须带同一谓词。

INSERT INTO sys_user (id, username, password, nickname, real_name, gender, status, deleted, create_time)
VALUES (2136027674121019395, 'admin',
        '$2a$10$4fQ/u0V2sVNrO1miCWMI7.LDOJA8bJttJ5hp7gMCkqBZppH6n.Mu.',
        '系统管理员', '系统管理员', 0, 1, 0, now())
ON CONFLICT (username) WHERE deleted = 0 DO NOTHING;

INSERT INTO sys_user_role (id, user_id, role_id, deleted, create_time)
VALUES (2136027674122000003, 2136027674121019395, 2136027674122000001, 0, now())
ON CONFLICT (id) DO NOTHING;
