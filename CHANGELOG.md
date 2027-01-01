# 更新日志

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

## [Unreleased]

### 修复

- **会话安全**：改密 / 禁用 / 锁定 / 删除用户后立即踢下线，旧 token 全部失效
- **模板唯一索引**：改部分唯一索引 `(template_code) WHERE deleted = 0`，逻辑删除后同 code 可重建
- **审计快照**：SysMailTemplate 登记进快照提供方（content 大字段剔除），邮件模板操作有 before/after diff
- **参数类型错误 400**：路径 / 查询参数类型不匹配不再落兜底 500（三语消息）
- **邮件投递可靠性**：渲染主题落 subject 快照列（超长截断防御）；记录详情对脏 JSON 降级 null 不再 500；
  requeue 走状态 CAS 抢占——多实例重试任务与人工重发并发下同一记录只投一次
- **发送入参边界**：收件人 / 附件数量与邮箱长度上限（按落库列宽反推，防超长 500），
  附件新增总量上限（默认 25MB，可配）
- **邮件 params 脱敏**：模板参数声明支持 secret 标记——渲染用原值，SENT 落库掩码，详情出口一律掩码；
  模板被删时 params 保守置 null
- **审计字段填充**：create_by / update_by 登录态自动填充，异步 / 定时线程无 Web 上下文留空
- **i18n 补漏**：4 处硬编码校验消息占位符化并补齐三语
- **接口日志敏感键**：打码清单补验证码类（code/verifyCode/emailCode/smsCode/captcha/otp/pin）
  ——发验证码邮件的请求体不再把验证码明文写进 sys_api_log 与文件日志
- **XFF 防伪造**：仅在直连方为内网 / 回环（可信代理）时采纳 X-Forwarded-For 且取最右一段
  （追加语义下最右由可信代理写入，客户端伪造的首段无效），公网直连一律取直连地址；
  README 补反代覆盖模式建议（`proxy_set_header X-Forwarded-For $remote_addr`）
- **迁移脚本指纹守卫**：FlywayScriptContentGuardTest 锁定全部已发布脚本的 SHA-256——
  改已应用脚本的任何内容（含注释，会导致存量库 checksum mismatch）测试即红；
  新增迁移必须登记指纹，登记动作就是 review 闸口
- **种子迁移撞 ID**：user 角色种子 id 与 V20261226.1 的 sys_user_role 跨表撞值，
  换用未占用的雪花号；conflict target 改 `ON CONFLICT (code) WHERE deleted = 0`
  （谓词形态匹配部分唯一索引）——库里已有同 code 角色时幂等跳过而不是迁移失败
- **LIKE 通配符转义**：全仓模糊查询统一走 SqlLikeEscape 转义 `%` / `_` / `\`
  （8 处 MP like + 用户模块 XML ILIKE，SysUserServiceImpl#escapeLike 并入同一实现），
  搜索 `100%` 不再命中所有行
- **补守卫测试**：XFF 信任语义（5 场景）、SQL 转义、填充器上下文语义（3 场景）、
  日志打码验证码键（WebLogAspectTest）、迁移脚本指纹——本轮起功能修复必须带 guard

### 变更

- **Redis 装配缺失 fail-fast**：redis 语义下 Spring Data Redis 装配缺失直接启动失败，不再静默降级
  内存（多实例会话共享是安全底线）；内存实现必须显式声明 `sa-token.dao-mode=memory`
- **非 admin 角色权限**：内置 user 示例角色（只读查询 + 邮件发送），种子数据同步插入；
  未登记角色仍无任何权限，fork 者按业务在 RolePermission 登记
- **客户端 IP 收敛**：全仓 7 处取 IP 逻辑统一到 `CurrentUser.clientIp`（XFF 首段 → 直连地址，含 null 防御）
- **SMTP 握手开关环境变量化**：SMTP 认证 / 隐式 SSL / STARTTLS 三个开关全部走
  `MAIL_*` 环境变量；compose 的 JASYPT 密钥补 `:?` 强制校验
- **移除 Mailpit，回归真实 SMTP**：compose 的 mailpit 收信容器删除，`MAIL_*` 改为强制
  必填（漏配 compose 启动即报错，不再把邮件送进 FAILED）；`.env.example` 与 README
  改为真实服务商配置说明（465 SSL / 587 STARTTLS 口径）
- **CI**：JaCoCo 覆盖率报告（`mvn verify` 产出，CI 上传 artifact，不设强制阈值）+ Docker 镜像构建验证步骤
- **填充器热路径优化**：create_by/update_by 填充先用 Spring 请求上下文判空再调 Sa-Token，
  异步落库 / 定时任务的高频写入不再逐条走上下文异常 catch 路径

### 新增

- **电邮模块**：邮件模板存 DB（Thymeleaf `StringTemplateResolver` 渲染，code 唯一、
  params 参数契约）+ 发送记录表（PENDING/SENT/FAILED，params/attachments jsonb 快照）；
  发送支持抄送/密送/附件（复用上传产物、防穿越与大小上限）、默认异步可选同步、
  参数缺失/多传强校验；失败 30 分钟自动重试（最多 3 次）+ 记录页人工重发；
  SMTP 全环境变量注入，独立 `mail` profile；业务内部注入 `MailSendService` 直用
  投递 MIME 组装由 GreenMail 内嵌 SMTP 集成测试真实验证（收件人/抄送/密送/附件/转义）；
  模板变量统一 `${name}` 语法——渲染前自动补 Thymeleaf 内联标记（HTML 转义防注入、纯文本不转义）

- **操作审计日志**：管理操作的 before/after 变更记录落 sys_audit_log——`@AuditLog` 注解 +
  切面（proceed 前后各查一次库做**字段级 diff**：update 只记变更字段对、create/delete 记
  单侧全量、KICK 只记动作）；脱敏口径 password/token/secret 整键剔除、phone 打码、
  被操作对象的审计列不进 diff；失败只记安全类（403/429），与 error_log 口径一致；
  403 发生在权限拦截器层，PermissionInterceptor 读注解直接发审计事件；
  快照查询走 AuditSnapshotProvider（core 接口 / system 实现），异步落库与日志同款队列
- **过期日志定时清理**：`LogCleanupTask` 每天凌晨 2 点分批物理删除超保留期的
  sys_api_log/sys_error_log（默认 180 天，`app.log.cleanup.*` 可配保留天数/cron/批大小/开关）；
  清理走 Mapper 原生 SQL（DELETE WHERE id IN (SELECT ... LIMIT)）绕过 MP 逻辑删除拦截
  ——日志无软删语义，软删行同样物理清理；分批循环避免大事务长锁表；
  Testcontainers 集成测试覆盖「过期删/新鲜留/软删行也删/幂等」
- **日志查询接口**：`sys_api_log`/`sys_error_log` 从只写不读到可查——分页 + 详情共 4 个接口
  （`sys:log:query` 权限点），支持 traceId / 操作人 / 路径 / 报错来源 / 状态码 / 时间区间过滤；
  列表视图排除大字段（请求头与出入参原文、堆栈、serverInfo，MapStruct 白名单语义），
  原文走详情接口；列表查询 SQL 层 select 排除大列，避免一页数据把响应撑爆
- **生产配置模板**：`application-prod.yaml` 补全——此前 compose 以 `prod` profile 启动但
  文件只有 springdoc/jasypt 两项；现在 Swagger 关闭、Actuator 收敛到 health（详情不泄露）、
  DB/Redis/JWT/Jasypt 全部环境变量注入且不给默认值（fail fast，缺失启动即失败），
  覆盖 include 组合里 db/redis/sa 的开发默认值；README 部署章节补裸机部署与
  Flyway baseline 说明
- **MapStruct 接入 + 最小字段暴露**：编译期 DTO/Entity 映射（`SysUserConverter`/`SysRoleConverter`，
  零反射），`detail`/`page` 接口改出白名单 Vo——`password`、`lastLoginIp`、审计五件套
  彻底移出接口契约（此前靠响应前手动置空）；入参改用 `toEntity`/`updateEntity`，
  `password` 在 Converter 层 ignore、由 Controller 显式加密；
  `create`/`update` 去掉 `BeanUtils.copyProperties`（运行时反射、同名即拷无白名单语义）
- **接口消息国际化**：响应文案按 `Accept-Language` 头切换——`I18nConfig`（LocaleResolver +
  校验消息并进 Spring MessageSource）、`messages.properties`（中文兜底）与 `messages_en.properties`；
  异常 `message` 保留中文原文供日志/落库，`messageKey` 按请求语言解析响应；未登录按
  sa-token 异常类型细分文案（未携带 / 无效 / 过期 / 被踢下线）
- **Redis 接入**：`sa-token-redis-template` 由 `SaTokenDaoConfig` 显式注册（有 Redis 装配走
  Redis、无则内存兜底）+ `spring-boot-starter-data-redis`；`application-redis.yaml` +
  `redis` profile（已进主配置默认 include，无需手动激活）；compose 增加 redis 服务并纳入 app 依赖
- **踢人下线**：`POST /api/sys/users/{id}/kick`（`sys:user:kick`），强制该账号全部登录端失效，
  幂等语义（不在线返回成功提示）

### 变更

- **Sa-Token 切 Mixin 模式**（原 Stateless）：token 仍是 JWT，会话迁入 Redis——登出即删会话、
  `/api/sys/renew` 换发后旧 token 立即作废、支持按账号踢下线；`is-share=false` 每端独立 token
- **数据库默认指向本地**：`application-db.yaml` 改为 `localhost/pgsql-dev`，远端库用环境变量覆盖

## [1.0.0] - 2026-12-24

脚手架首个完整版本：从零搭好 Spring Boot 4 后端骨架，fork 即可开业务。

### 新增

- **基础骨架**：统一响应（`code` 即 HTTP 状态码）、全局异常处理、traceId 全链路
  （Filter 生成 → MDC → 响应头 → 出站透传 → 异步线程）、参数校验、Long 转字符串、
  虚拟线程、优雅停机
- **鉴权（Sa-Token 无状态 JWT）**：全局登录拦截（白名单外全部 `checkLogin`）、登录失败锁定
  （登录名 + IP 双维度）、`/api/sys/me` 当前用户信息、`/api/sys/logout` 登出、
  `/api/sys/renew` token 换发（无状态续期）
- **RBAC 最小集**：`sys_role` / `sys_user_role` 两表（Flyway V20261224.4，内置 admin 角色与初始绑定）、
  `@RequiresPermission` 权限点注解 + `PermissionInterceptor` 比对（`admin` 直通）、
  角色 → 权限点映射常量 `RolePermission`（表驱动留给 fork 扩展）
- **接口与报错日志落库**：`sys_api_log` / `sys_error_log`（雪花主键、jsonb、审计字段齐全），
  切面采集 + 异步落库（有界队列防背压），报错只记 5xx 与 403/429（安全审计口径），
  敏感字段两层脱敏
- **本地缓存**：`@EnableCaching` + CaffeineCacheManager（写后 60 秒过期、按需创建），
  鉴权热路径的角色码查询已接入，变更同步失效
- **通用限流 / 防重复提交**：`@RateLimit`（IP / 用户 / 全局固定窗口，超限 429）、
  `@RepeatSubmit`（同调用方同参数防手抖，业务失败撤销标记）
- **示例模块**：文件上传下载（扩展名白名单 + 路径穿越防护 + 本地磁盘存储）、
  用户 Excel 导入导出（FastExcel；导入失败行明细返回、防重复提交）
- **容器化**：三阶段 Dockerfile（jarmode 分层）、`docker-compose.yml`（app + PG 17，
  Redis 注释预留，密钥强制必填）、`.env.example`
- **文档**：README 全量约定与踩坑记录、CHANGELOG

### 构建

- Spring Boot 4.2.1 / JDK 25；安全版本显式锁定：pgjdbc 42.7.15、jasypt 6.1.1、
  BouncyCastle 1.87、Sa-Token 1.46.0（Boot 4 专用 starter）、MyBatis-Plus 3.5.19（boot4 starter）
- 测试：JUnit 5 + Mockito + Testcontainers（jsonb roundtrip 与 401/403 日志链路集成用例，
  本机无 Docker 自动跳过，CI 全量跑）
