-- 全量初始化快照（数据）。与 V20261224.1 配套，行数据逐列导出自运行库。
--
-- ON CONFLICT DO NOTHING：库中已有同主键 / 同唯一键的行时跳过该行，重复执行为空操作
-- （快照脚本特例，常规变更脚本仍坚持「报错优于静默跳过」）。

INSERT INTO sys_user (id, username, password, nickname, real_name, phone, email, avatar,
                      gender, birthday, status, dept_id, last_login_time, last_login_ip, remark,
                      deleted, create_by, create_time, update_by, update_time)
VALUES (2136027674121019394,
        'zjc',
        '$2a$10$wzk6Oyq.ez6ZUV7wDrBBKOY1o9n19.7FjcgtQNJv89htSpBWQ0yrG',
        'zjc',
        'zjc',
        '16266077315',
        'user@example.com',
        'string',
        0,
        DATE '2026-12-24',
        0,
        0,
        NULL,
        NULL,
        'string',
        0,
        NULL,
        TIMESTAMP '2026-12-24 17:14:17.644423',
        NULL,
        TIMESTAMP '2026-12-24 17:14:17.644423')
ON CONFLICT DO NOTHING;
