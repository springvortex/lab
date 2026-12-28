-- 修正 sys_mail_template.subject 的列注释：V20261228.2 里写的 "{param}" 形式不会生效
-- （真实模板变量语法是 dollar 符号 + 大括号包裹，渲染前会自动补 Thymeleaf 内联标记）。
-- 已应用 V20261228.2 的库不重跑旧脚本（checksum 不能动），用本脚本覆盖注释；
-- 本文件任何位置（含注释）都不能出现 dollar 符号加大括号——Flyway 占位符解析对注释同样生效。
COMMENT ON COLUMN sys_mail_template.subject IS '主题模板，模板变量写法与渲染前的内联标记补全见 MailAsyncSender.BARE_INLINE';
