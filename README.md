# 脚手架先搭好，剩下只管写业务

Spring Boot 4.2.1 + JDK 25 的后端模板：统一响应、全局异常、链路追踪、参数校验、Sa-Token 鉴权、MyBatis-Plus 全套配好，
拿到就能开新模块，不用每次从零配一遍。

```bash
git clone -b release/v1.0.0 git@github.com:springvortex/lab.git
```

---

## 1. 技术栈

| 组件 | 版本 | 说明 |
|---|---|---|
| Spring Boot | 4.2.1 | 父 POM 统一管理版本 |
| JDK | 25 | 构建和运行都必须是 25 |
| PostgreSQL | 17.6 | 驱动 42.7.15（显式锁版本，旧版有安全公告） |
| Flyway | 12.4.0 | 数据库迁移，**要引三个坐标**：`spring-boot-flyway`（Boot 4 把 Flyway 自动配置拆成了独立模块，缺了它启动时完全不跑迁移、零报错）、`flyway-core`、`flyway-database-postgresql`（Flyway 10 起各库支持被拆出，缺了报 `no database found for jdbc url`） |
| MyBatis-Plus | 3.5.19 | 另有 `mybatis-plus-jsqlparser`——分页插件自 3.5.9 起被拆出，不引会编译不过 |
| Sa-Token | 1.46.0 | 鉴权 + JWT（Mixin 模式，会话存 Redis）：`sa-token-spring-boot4-starter` + `sa-token-jwt` + `sa-token-redis-template`，装配见 `SaTokenAuthConfig` / `SaTokenDaoConfig` |
| MapStruct | 1.6.3 | 编译期 DTO/Entity 映射（零反射），处理器顺序 lombok → lombok-mapstruct-binding → mapstruct-processor 见 pom |
| Caffeine | — | 本地缓存（Boot 管理版本）：`@EnableCaching` + CaffeineCacheManager，见 `CacheConfig`；鉴权热路径的角色码查询已接入 |
| FastExcel | 1.2.0 | Excel 导入导出（EasyExcel 停更后的官方继任，API 兼容），示例见用户导入导出接口 |
| springdoc | 3.3.1 | Swagger UI，**大版本要跟 Boot 对齐**（2.x 对应 Boot 3，3.x 对应 Boot 4） |
| jasypt | 6.1.1 | 配置项加密（PBEWITHHMACSHA512ANDAES_256） |
| Lombok | — | 只用于编译期生成代码，不进运行期 classpath |

另外还有 Actuator、RestClient、AspectJ、Validation、devtools，都在 `pom.xml` 里，每个依赖上方有一行用途说明。

## 2. 跑起来

**第一步：确认 JDK 25**

```bash
java -version        # 不是 25 的话 mvn 会直接失败
export JAVA_HOME=/path/to/jdk-25
```

**第二步：数据库**

最快的路子：`cp .env.example .env` 改掉两个必填密钥，然后 `docker compose up -d --build`，
PG 17 + 应用一键起（见第 10 节容器化），Flyway 自动建表。

不想用 Docker 就指向已有库。默认配置指向本地库（见 `application-db.yaml`，需先建好
`pgsql-dev` 用户与同名数据库；空库由 Flyway 全量初始化）。本地开发想换库用环境变量，不用改文件：

```bash
export DB_URL="jdbc:postgresql://localhost:5432/pgsql-dev?currentSchema=public"
export DB_USERNAME=pgsql-dev DB_PASSWORD=pgsql@2026
```

**建表不用手动做** —— 迁移脚本在 `resources/db`，应用启动时 Flyway 自动执行。
空库会跑全部迁移；非空库首次接入时把现状记为基线（版本取 `baseline-version`，
当前是 `"20261010.1"`），不重跑历史脚本。

**迁移脚本的目录与命名**：

```
src/main/resources/db/
├── V20261224.1__init_full_schema.sql   全量初始化快照（结构）
├── V20261224.2__init_full_data.sql     全量初始化快照（数据）
├── V20261224.3__create_sys_log_tables.sql  接口/报错日志两表
├── V20261224.4__create_rbac_tables.sql     角色与用户角色绑定
└── V20261226.1__add_default_admin.sql      内置默认管理员
```

版本号 = **日期 + 当日序号**，全局唯一，顺延递增。**不要改已执行过的脚本**（Flyway 会校验
checksum，改了启动直接失败），要调整就新增一个。

**换环境 / 新库初始化**：脚本里的对象名不带 schema 前缀，实际建到哪个模式取自 DB_URL 里的
`currentSchema`（默认 `public`），改连接串即换模式，脚本零改动；目标模式需已存在
（`public` 天然存在）。空库启动时按版本号顺序执行全部脚本，结构 + 数据一步到位。快照脚本
（`init_full_*`）是幂等写法（`IF NOT EXISTS` / `ON CONFLICT DO NOTHING`），重复执行为空操作；
其余变更脚本仍然「报错优于静默跳过」。

**第三步：启动**

```bash
mvn spring-boot:run
```

| 入口 | 地址 |
|---|---|
| Swagger UI | http://localhost:8000/swagger-ui/index.html |
| 健康检查 | http://localhost:8000/actuator/health |

Swagger 打开默认停在「系统 API」分组。调业务接口先点右上角 **Authorize**，把登录返回的
`data.tokenValue` 原样粘进 Authorization（不带 Bearer 前缀），之后的请求会自动带上。

**默认账号**：内置管理员 `admin` / `admin@2026`（Flyway 迁移 `V20261226.1` 自动创建，
已绑定内置 `admin` 角色 = 全部权限点）。种子里的 `zjc` 是作者个人账号，密码不公开，
fork 者忽略即可。

**首次登录后先改密**：`PUT /api/sys/users/{id}` 传非空 `password` 即改（留空表示不动）。
`admin@2026` 是公开的出厂密码，**任何对外部署都必须先改掉它**，或直接删除该账号
（`DELETE /api/sys/users/{id}`，仍需保留作者账号场景另说）。

## 3. 项目结构

```
com.zjc.demo
├── common/                     全局公共，不依赖任何业务
│   ├── constant/web/           响应码、错误码契约、traceId 常量
│   ├── constant/system/        业务枚举字典（Gender、UserStatus）
│   ├── dict/                   字典契约与注册表
│   ├── entity/                 BaseEntity
│   └── web/                    ApiResponse、PageResult
├── core/                       基础设施，与业务无关
│   ├── aop/                    WebLogAspect：接口出入参、耗时、打码与接口日志采集
│   ├── async/                  MDC 透传 + 异步耗时埋点
│   ├── client/                 出站请求的 traceId 透传
│   ├── config/                 各项配置（Sa-Token 装配、CacheConfig 等）
│   ├── exception/              BusinessException + 全局处理器（报错日志埋点）
│   ├── filter/                 TraceIdFilter
│   ├── log/                    日志脱敏转换器 + 接口/报错日志事件（ApiAccessEvent、ErrorReportEvent）
│   ├── ratelimit/              @RateLimit 限流 + @RepeatSubmit 防重复提交（注解 + 切面）
│   ├── security/               CurrentUser：当前登录用户上下文工具
│   └── typehandler/            PgJsonbTypeHandler：jsonb 列 TypeHandler
├── system/                     业务模块：系统管理
│   ├── config/                 RbacConfig：权限拦截器注册（order 200）
│   ├── controller/             SysUserController、SysRoleController、AuthController、FileController
│   ├── log/                    SysLogRecorder：接口/报错日志异步落库
│   ├── security/               @RequiresPermission 注解 + PermissionInterceptor 权限比对
│   └── dto/ entity/ mapper/ service/
└── jasypt/                     业务模块：配置项加解密
```

业务模块内部按 `controller / service / service.impl / mapper / entity / dto` 分层；
没有持久化的模块可以只有前三个（如 `jasypt`）。`common` 和 `core` 里不出现任何业务概念。

## 4. 接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/sys/login` | 登录，返回 JWT（Mixin 模式，会话存 Redis）；连续失败 5 次临时锁定 15 分钟 |
| GET | `/api/sys/me` | 当前用户信息（角色码 + 权限点合集，前端按钮级显隐用） |
| POST | `/api/sys/logout` | 登出：删除当前 token 的 Redis 会话，token 立即失效 |
| POST | `/api/sys/renew` | token 换发：注销当前会话后重签全新 JWT，旧 token 立即失效 |
| POST | `/api/sys/users/{id}/kick` | 踢人下线（`sys:user:kick`）：强制该账号全部登录端失效 |
| POST | `/api/sys/users` | 新增用户（权限点 `sys:user:create`） |
| GET | `/api/sys/users/{id}` | 用户详情（`sys:user:query`） |
| GET | `/api/sys/users` | 分页查询（`sys:user:query`；keyword / status / deptId） |
| PUT | `/api/sys/users/{id}` | 修改（`sys:user:update`），`password` 留空表示不改密码 |
| PUT | `/api/sys/users/{id}/status` | 改状态（`sys:user:update`） |
| DELETE | `/api/sys/users/{id}` | 删除（`sys:user:delete`，逻辑删除） |
| GET | `/api/sys/users/export` | 导出用户 Excel（`sys:user:export`；同一用户 60 秒限 5 次） |
| POST | `/api/sys/users/import` | 导入用户 Excel（`sys:user:import`；失败行明细返回，10 秒防重复提交） |
| PUT | `/api/sys/users/{id}/roles` | 分配用户角色（`sys:user:role:assign`，全量替换） |
| GET | `/api/sys/users/{id}/roles` | 查询用户角色码（`sys:user:query`） |
| POST | `/api/sys/roles` | 新建角色（`sys:role:manage`） |
| DELETE | `/api/sys/roles/{id}` | 删除角色并级联解绑（`sys:role:manage`） |
| GET | `/api/sys/roles` | 分页查询角色（`sys:role:manage`） |
| POST | `/api/sys/mail/send` | 发送邮件（`sys:mail:send`；模板参数强校验、默认异步可选同步，同一用户 60 秒限 5 次） |
| GET | `/api/sys/mail/records` | 分页查发送记录（`sys:mail:record:query`；templateCode / status / 收件人关键字） |
| GET | `/api/sys/mail/records/{id}` | 记录详情：渲染主题、params 与附件快照（secret 参数出口掩码） |
| POST | `/api/sys/mail/records/{id}/resend` | 失败重发（按快照回放渲染；状态 CAS 抢占，并发重发不重复投递） |
| POST | `/api/sys/mail/templates` | 新建模板（`sys:mail:template:create`；params 声明含 secret 敏感标记） |
| PUT | `/api/sys/mail/templates/{id}` | 修改模板（`sys:mail:template:update`） |
| GET | `/api/sys/mail/templates/{id}` | 模板详情（`sys:mail:template:query`） |
| GET | `/api/sys/mail/templates` | 分页查模板（`sys:mail:template:query`；keyword / enabled） |
| DELETE | `/api/sys/mail/templates/{id}` | 删除模板（`sys:mail:template:delete`，逻辑删除；同 code 可重建） |
| POST | `/api/files` | 上传文件（示例：扩展名白名单，2 秒防重复提交） |
| GET | `/api/files/{yyyyMM}/{name}` | 下载文件（示例：路径穿越防护） |
| GET | `/api/sys/logs/api` | 分页查接口调用日志（`sys:log:query`；traceId/用户/路径/状态码/时间区间，列表不含大字段） |
| GET | `/api/sys/logs/api/{id}` | 接口日志详情：含脱敏后的请求头与出入参原文 |
| GET | `/api/sys/logs/error` | 分页查报错日志（`sys:log:query`；来源/关键字/状态码/时间区间，列表不含堆栈） |
| GET | `/api/sys/logs/error/{id}` | 报错日志详情：含堆栈、入参快照与主机信息 |
| GET | `/api/sys/logs/audit` | 分页查操作审计（`sys:log:query`；对象类型/动作/成功与否/时间区间，列表不含 before/after） |
| GET | `/api/sys/logs/audit/{id}` | 审计详情：含 before/after 快照原文（脱敏 JSON，模板正文大字段已剔除） |
| GET | `/api/sys/dicts` | 列出全部字典类型 |
| GET | `/api/sys/dicts/{type}` | 查字典项，如 `user-status` |
| GET | `/api/jasypt/encrypt` | 生成密文（prod 环境接口不存在） |
| GET | `/api/jasypt/decrypt` | 解开密文（prod 环境接口不存在） |

新增字典不用改配置：写一个实现 `DictItem` 的枚举就会被自动收录，
类型名由类名转 kebab-case 得到（`UserStatus` → `user-status`）。

## 5. 已经替你定好的约定

**响应体的 `code` 就是 HTTP 状态码。** 不是「HTTP 200 + 业务码」那套，网关重试、APM 告警、
前端拦截器都能直接按状态码工作。响应结构固定为 `success + code + message + data + traceId + timestamp`。

**异常分两类。** 可预期的业务失败抛 `BusinessException`，全局处理器按 WARN 记一行、不打堆栈；
程序缺陷抛其他运行时异常，走 ERROR + 完整堆栈。响应体里永远不含堆栈。

**日志默认脱敏，分两层。** `WebLogAspect` 把 JSON 入参/出参里的 password、phone、idCard、token 等
字段值整体替换成 `***`（主防线，覆盖无格式的密码）；自由文本里的手机号、身份证、银行卡（16 位
且过 Luhn 校验，防止误伤雪花 ID/订单号）由 logback 的 `%desensitize` 转换器兜底。
异常堆栈不经过脱敏，别把敏感数据塞进异常消息；要加敏感字段名改 `WebLogAspect.SENSITIVE_JSON_KEY`。

**traceId 贯穿全链路。** `TraceIdFilter` 生成或沿用上游下发的 ID → 写进 MDC → 输出到日志 →
回填响应体 → 出站请求自动带上 → 异步线程由 `TaskDecorator` 透传。
排查时一条命令捞完整链路：`grep '<traceId>' logs/*/*.log`。

**鉴权走 Sa-Token 的 JWT（Mixin 模式）。** 除登录与文档端点（白名单见 `SaTokenAuthConfig`）外，接口都要求
已登录：请求带 `Authorization: <token>` 头，token 从登录接口的 `data.tokenValue` 拿。token 仍是
JWT（携带身份），但会话与 token 状态存 Redis（`application-redis.yaml` 的 `spring.data.redis` 连接，
key 自带 `satoken:` 前缀与业务缓存天然隔离）：
可踢人下线（`kick` 接口）、登出即删会话、`/api/sys/renew` 换发后旧 token 立即作废。Redis 属必需组件，
`redis` profile 已进主配置默认 include，本地起服务记得先起 Redis（OrbStack 或 compose）。
`timeout` 同时约束 Redis 会话与 JWT 有效期（默认 7 天）。
未登录访问统一返回 401；登录失败锁定按登录名与 IP 双维度计数（内存），发生在签发之前。

**RBAC 是「角色表 + 权限点注解」的最小实现，权限点不入库。** 接口需要权限时挂
`@RequiresPermission("sys:user:create")`，`PermissionInterceptor`（注册 order 200，晚于登录校验）
取当前用户角色码比对；持有内置 `admin` 角色直通全部接口。角色 → 权限点的映射在常量类
`RolePermission`（fork 要表驱动时加 `sys_role_permission` 表并改拦截器取数即可，注解零改动）。
`GET /api/sys/me` 返回角色码与权限点合集，前端按钮级显隐直接用。角色码查询是鉴权热路径，
已接 Caffeine 缓存（60 秒），改绑定 / 删角色会同步失效缓存，权限即时生效。
不满足权限抛 403，走安全日志落库链路（sys_error_log 记 SECURITY 来源）。

**本地缓存用 Caffeine，`@Cacheable` 直接用。** `CacheConfig` 开了 `@EnableCaching`，
CaffeineCacheManager 写后 60 秒过期、按需创建 cacheNames，业务加缓存零配置；
集群要共享时把 CacheManager 换成 Redis 实现，注解代码不动。注意坑 11（自调用失效）。

**通用限流 / 防重复提交是两个注解。** `@RateLimit(max, windowSeconds, dimension)` 按
IP / 用户 / 全局做固定窗口计数，超限 429（导出接口挂了 USER 维度 60 秒 5 次）；
`@RepeatSubmit(intervalSeconds)` 拦「同调用方 + 同参数」的重复提交，业务抛异常会撤销标记
允许立即重试（上传接口挂了 2 秒防手抖）。都是单机内存实现，多实例各算各的，接 Redis 换切面实现即可。

**密码强度按配置档位校验。** `app.security.password-policy.level` 三档（SIMPLE=仅长度 /
MEDIUM=字母+数字 / STRONG=大写+小写+数字+特殊字符），`min-length` 默认 8；
生效入口是 `@PasswordStrength` 注解（SysUserDto.password）与 Excel 导入行校验，
违规消息走 i18n。登录不受影响——强度只在设置 / 修改密码时校验。

**上传文件有文件头校验。** 扩展名可伪造，写入前比对内容前几字节与该扩展名的
已知 magic bytes（jpg/png/pdf/zip 容器等），不符抛 400；文本类无文件头跳过，
由扩展名白名单兜底。

**电邮模块：模板存 DB，参数契约强校验。** `sys_mail_template` 按业务代码（如
`WELCOME`）存 Thymeleaf 模板，`StringTemplateResolver` 直接渲染字符串不落文件；
`params` 列声明参数契约（name/desc/required），发送时校验传入参数与声明完全一致
——缺必填、传未声明 key 都 400，「参数个数」由集合相等天然保证。发送默认异步
（`async=false` 同步等待 SMTP 结果），先落 `sys_mail_record`（PENDING → SENT/FAILED，
收抄送 / 密送 / 附件快照全记），失败由 `MailRetryTask` 每 30 分钟按参数快照回放重试
（最多 3 次，可配 `app.mail.retry.*`），也可在记录页人工重发。SMTP 连接参数全在
`application-mail.yaml` 环境变量注入，`spring.mail.username` 兼作默认发件人；
未配置真实 SMTP 不影响启动，发送时才真正连接。业务代码内部发邮件直接注入
`MailSendService`，不走 HTTP。

**接口与报错日志自动落库。** `WebLogAspect` 把每次请求的出入参（脱敏 + 8KB 截断）异步写入
`sys_api_log`；`GlobalExceptionHandler` 命中规则时异步写入 `sys_error_log`：5xx 全记（SYSTEM）、
403/429 记（SECURITY），400/401/404 不记。两表靠 `trace_id` 关联；队列打满即丢弃并节流告警，
日志任何故障不外溢到请求链路。登录时 username 写进 JWT extra，日志的 username 冗余列从 token
解析，落库不用查库。

**响应消息已国际化，按 `Accept-Language` 头切换。** `I18nConfig` 注册 LocaleResolver（未带头
回退简体中文）+ 校验消息并进 Spring MessageSource；`GlobalExceptionHandler` 与业务异常按
`messages*.properties`（`i18n/` 目录下：默认中文兜底、`messages_en.properties` 英文）解析文案——
异常里的 `message` 是中文原文（日志与落库用），`messageKey` 指向消息文件供响应时按请求语言解析。
key 约定见消息文件头注释：`error.<状态码>` 框架通用、`error.token.*` 会话细分、
`error.<业务>` 高频文案、`validation.*` 校验占位符。内置语言：中文（兜底）、英文
（`messages_en.properties`）、港繁（`messages_zh_HK.properties`，命中 `zh-HK` 头）；
新增语言照抄对应文件补一份；校验注解直接写 `{validation.xxx}` 占位符即可参与翻译。

**过期日志自动清理，保留期可配。** `LogCleanupTask` 每天凌晨 2 点分批物理删除超过
`app.log.cleanup.retention-days`（默认 180 天）的日志，`cron`/`batch-size`/`enabled` 都可配，
关闭后改走 DBA 脚本。清理走原生 SQL 绕过 MP 逻辑删除（见踩坑 12），软删行同样被清；
多实例部署下删除幂等安全，引入不可重复执行的任务时建议接 ShedLock。

**管理操作走注解审计，before/after 记进 sys_audit_log。** 写操作挂
`@AuditLog(action, objectType, objectIdParam)`（示例见 SysUserController 的五处），切面在
proceed 前后各查一次库取快照并做**字段级 diff**——update 只记变更字段对，create/delete 记
单侧全量，KICK 只记动作。脱敏口径：password/token/secret 整键剔除（密文也不留）、
phone 打码中段、email 明文，被操作对象的审计列（update_time 等）不进 diff 防噪音。
失败只记安全类（403/429），与 error_log 口径一致；**403 发生在权限拦截器层，切面拦不到**，
由 PermissionInterceptor 读注解直接发事件。快照查询走
`AuditSnapshotProvider`（core 接口 / system 实现），新增可审计对象在实现类登记一个 case。
审计落库与日志同款异步队列（打满即丢不反压业务），trace_id 与技术日志互相串联。

**实体继承 `BaseEntity`。** 主键（雪花 ID）、逻辑删除、审计字段都在基类，时间字段由
`MybatisPlusMetaObjectHandler` 自动填充，业务代码不用手写 `setCreateTime`。

**入参 DTO 不继承 `BaseEntity`。** 基类里的字段全由服务端掌管，暴露给前端就等于让客户端能改主键、
伪造创建时间、甚至传 `deleted=1` 绕开逻辑删除。DTO 只收客户端真正该填的字段。

**Entity 不直接出接口，出参一律走 MapStruct 白名单 Vo。** 每个模块写 `XxxConverter`
（`@Mapper(componentModel = "spring")`，示例见 `system/converter/`），出参 `XxxVo` 只声明
对外字段——Vo 没写的字段（password、lastLoginIp、审计五件套）编译期就进不了响应，
Entity 新增字段也不会自动泄漏，这是 `BeanUtils.copyProperties` 给不了的白名单语义。
`unmappedTargetPolicy = ERROR` 保证 Vo 字段漏写映射直接编译失败；密码明文转密文是业务规则，
Converter 里 `password` 一律 `ignore`，由 Controller 调 `passwordEncoder` 显式赋值。
切片测试（@WebMvcTest）要显式 `@Import` 生成的 `XxxConverterImpl`（切片不扫描 @Component）。

**新增文档分组要同步排除清单。** `OpenApiConfig` 里每个业务分组都要在 `defaultApi()` 的
`packagesToExclude` 里登记，否则接口会在两个分组里各出现一次。

## 6. 配置怎么改

配置拆成几个文件，由 `application.yaml` 的 `profiles.include` 叠加：

| 文件 | 放什么 |
|---|---|
| `application.yaml` | 骨架：端口、应用名、profile 开关 |
| `config/application-pub.yaml` | 全环境通用：虚拟线程、Tomcat、上传限制、优雅停机、Jackson 时区、Actuator 暴露清单 |
| `config/application-cors.yaml` | 跨域、Long 转 String |
| `config/application-db.yaml` | 数据源、Hikari、MyBatis-Plus |
| `config/application-jasypt.yaml` | 加密算法与前后缀 |
| `config/application-sa.yaml` | Sa-Token：token 头名、有效期、JWT 密钥（生产用 `JWT_SECRET_KEY` 环境变量覆盖） |
| `config/application-redis.yaml` | Redis 连接：Sa-Token 会话与限流计数共用（Boot4 alone 模块，会话存 Redis） |
| `config/application-mail.yaml` | SMTP：全环境变量注入（`MAIL_*`），启动不连接；本地联调默认指向 Mailpit（见第 10 节） |
| `config/application-{dev,test,prod}.yaml` | 环境差异项：接口文档开关、加密密钥 |

优先级：后激活的 profile 覆盖先激活的——`include` 进来的在前、`active` 指定的在后
（启动日志的激活顺序就是 `pub, cors, db, jasypt, sa, redis, mail, dev`），所以 dev / prod 能覆盖公共值。
已在真实配置下实测。

几个常改的：

```yaml
app.cors.allowed-origins      # 默认 * ，生产必须收敛到具体域名
app.jackson.long-to-string    # 雪花 ID 转字符串，默认开
server.port                   # 默认 8000
spring.servlet.multipart.max-file-size      # 默认 20MB，单文件上限
management.endpoints.web.exposure.include   # 默认 health,info,metrics
```

`DB_URL` / `DB_USERNAME` / `DB_PASSWORD` 三个环境变量是给部署用的，文件里的默认值只是本地开发方便。

## 7. 加一个新业务模块

以 `order` 为例，照着 `system` 抄一遍：

1. `order/entity/Order.java` —— 继承 `BaseEntity`，标 `@TableName`，业务字段自己加
2. `order/mapper/OrderMapper.java` —— `@Mapper` + `extends BaseMapper<Order>`
3. `resources/mapper/order/OrderMapper.xml` —— 只在需要自定义 SQL 时建，`namespace` 写接口全限定名
4. `order/service/OrderService.java` + `impl/` —— `extends IService` / `ServiceImpl<Mapper, Entity>`
5. `order/controller/OrderController.java` —— 路径完整写在方法上，不在类上加 `@RequestMapping`
6. `OpenApiConfig` 加一个 `GroupedOpenApi` Bean，**并把包名加进 `defaultApi()` 的 `packagesToExclude`**
7. 建表语句写成 `db/V<日期>.<序号>__create_order.sql`（版本号顺延，别改历史脚本）

`@MapperScan("com.zjc.demo.**.mapper")` 和 `type-aliases-package: com.zjc.demo.**.entity` 都是通配的，
新模块不用改这两处配置。

## 8. 测试

三层，按需加：

| 层 | 示例 | 特点 |
|---|---|---|
| 纯单元 | `ApiResponseTest` | 不起 Spring，毫秒级 |
| 切片 | `SysUserControllerTest`（`@WebMvcTest`） | 只装配 Controller + 全局异常处理器 + Sa-Token 拦截器，Service 用 `@MockitoBean` mock；受保护接口的用例先走真实登录换 token |
| 集成 | `SysUserMapperTest`（`@SpringBootTest` + Testcontainers） | 一次性 PostgreSQL 容器，Flyway 用快照脚本自动初始化全库；本机没 Docker 整类自动跳过 |
| 投递集成 | `MailAsyncSenderTest`（GreenMail） | 内嵌 SMTP 真实收信，验证 MIME 组装全链路（收件人/抄送/密送/附件/参数转义防注入/停用与 SMTP 故障路径），不依赖外部服务 |

**测试上下文强制内存会话**：`src/test/resources/application.yaml` 里 `sa-token.dao-mode: memory`
（本文件遮蔽主 application.yaml，profiles 也在此显式激活）。原因：Sa-Token 的 auto 系列 dao
在 `init(factory)` 时会把自身静态绑定到 SaManager 且绑定不随上下文关闭解开——测试上下文若
创建 Redis dao，关闭后的停止态连接工厂会毒化后续所有测试的登录链路（表现是 `LettuceConnectionFactory
has been STOPPED`）。Redis 会话链路留给生产配置与启动冒烟验证。

```bash
mvn test     # 全部测试不依赖外部库
mvn verify   # 测试 + 打包，并产出 JaCoCo 覆盖率报告（target/site/jacoco/index.html）
```

约定：

- 集成用例数据用 `it-` 前缀隔离，用例前后**物理清理**
- mock 用 Spring 自带的 `@MockitoBean`——Boot 4 移除了 `@MockBean`
- `@WebMvcTest` 在 `spring-boot-webmvc-test` 模块里，starter-test 不带，pom 已显式引入
- 集成用例用 Testcontainers（`@ServiceConnection` 自动装配数据源），CI 全量跑测试
- 日志落库链路有集成用例（`SysLogMapperTest`）：jsonb 读写 roundtrip + 401/403 触发落库

## 9. 踩过的坑

**1. `mvn clean` 和 devtools 会打架。** clean 清空 `target` 后，devtools 可能在「XML 已拷贝、
class 还没编译完」的空档重启，报 `Could not resolve type alias 'Xxx'` 或 `Failed to parse mapping resource`。
这是假象，别去改代码 —— 重新 `mvn compile` 或重启一次就正常。

**2. `mapper-locations` 必须用双星。** 只有 `classpath*:/mapper/**/*.xml` 能扫到子目录；
写成单星 `/mapper/*.xml` 时子目录里的 XML **静默不加载**，表现为「自定义查询找不到 statement」。

**3. XML 注释里不能出现连续两个短横。** XML 规范禁止，会直接解析失败。
`logback-spring.xml` 里踩过一次，改完 XML 一定要验证：

```bash
python3 -c "import xml.dom.minidom; xml.dom.minidom.parse('文件路径')"
```

**4. `@Version` 为 `null` 时乐观锁整段跳过。** 建表必须是 `NOT NULL DEFAULT 0`，否则这张表看起来
有乐观锁、实际零保护，而且不报错。当前 `sys_user` 没有开乐观锁。

**5. `strictUpdateFill` 遇到非空值会跳过。** 更新场景下实体是从库里查出来的、`updateTime` 必然非空，
用它就永远填不上。`MybatisPlusMetaObjectHandler.updateFill` 因此改成了直接赋值。

**6. `{@link}` 不能指向 Lombok 生成的方法。** getter 是编译期生成的，javadoc 工具看不到，
`-Xdoclint` 会报「找不到引用」。校验命令（输出进 target，不会污染 git status）：

```bash
mvn javadoc:javadoc -Ddoclint=all,-missing -Dmaven.javadoc.failOnWarnings=true
```

**7. yaml 里的版本号必须加引号。** `baseline-version: 20261010.1` 不加引号会被 YAML 当成小数
解析成 Double，Flyway 拿到科学计数法 `2.02610101E7`，启动报
`Version may only contain 0..9 and . (dot)`。写成 `baseline-version: "20261010.1"` 即可。
同理适用于其他「长得像数字」的配置值。

**8. Boot 4 的自动配置是拆开的，缺模块零报错。** 只引 `flyway-core` 不会跑迁移——
`FlywayAutoConfiguration` 在独立的 `spring-boot-flyway` 模块里，缺了它启动日志里
一行 flyway 都没有、也不报错。怀疑自动配置没生效时，先
`jps -l` 找 pid，再 `jcmd <pid> VM.system_properties | tr ':' '\n' | grep -c flyway`
看真实 classpath 里有没有对应模块。

**9. 上传超限的 413 客户端可能收不到。** 超限后 Tomcat 还要不要把请求体读完由
`server.tomcat.max-swallow-size` 决定：读不完就掐连接，前端只能看到网络错误而不是 413。
pub 里把它配成比上传上限略大，就是为了让响应能送出去；不想读设 `-1`。

**10. jsonb 列不能直接 setString。** pgjdbc 默认把字符串参数按 varchar 发送，直接插 jsonb 列报
`column is of type jsonb but expression is of type character varying`。解法是自定义
`PgJsonbTypeHandler`：`setObject(i, value, Types.OTHER)` 让该参数以「类型未指定」发送，由服务端
按目标列转译。不要改全局 `stringtype=unspecified`——会影响所有字符串参数，掩盖其他列的类型错误。

**11. `@Cacheable` 自调用不生效。** 同一个 Bean 里 `this.method()` 调用带缓存注解的方法，走的是
原始对象不是代理，缓存静默失效且不报错。本仓库的用法都是「拦截器 / Controller 调 Service」
（跨 Bean，走代理）所以没踩到；要在 Service 内部复用缓存方法时，把查询拆到另一个 Bean，
或注入自身代理。同理 `@CacheEvict` 的方法也必须从外部调用。

**12. MP 开启逻辑删除后，物理删除必须走原生 SQL。** 全局 `logic-delete-field: deleted`
会让 BaseMapper 的所有 delete 都被拦截成 `UPDATE SET deleted=1`——日志表的过期清理
（`LogCleanupTask`）需要的是物理删除，MP 方法完全够不着。解法是 Mapper 写 `@Delete` 原生
SQL（`DELETE WHERE id IN (SELECT ... LIMIT n)`，PG 的 DELETE 不支持直接 LIMIT），
顺带解决分批删控制事务体量的问题。日志这类「无软删语义、过期即消失」的表，软删行也要能被清理触达。

**13. 不要把 SaManager 的上下文换成 ReadOnly 实现。** Sa-Token 1.46 starter 的上下文过滤器链
（ContextFilter 写 ThreadLocal box → CorsFilter 读 box）依赖 `SaManager.getSaTokenContext()`
是 ThreadLocal 系实现；把它覆盖成 `SaTokenContextForSpringInJakartaServlet`（ReadOnly）后，
`setContext` 变空操作、`getModelBox()` 恒为 null，**任何进过滤器链的请求都会在 CorsFilter 抛
NPE**——生产与 @SpringBootTest 同炸，@WebMvcTest 因不装配 starter 自动配置而侥幸通过，
本地无 Docker 跳过集成用例就完全看不见。正确姿势是 `SaTokenContextHybrid`：写路径委托
ThreadLocal（配套过滤器链），ThreadLocal 无值时 getModelBox 就地构造只读 box（配套切片与
非 HTTP 场景）。教训：切片测试全绿 ≠ 全链路无恙，集成用例必须真跑一次。

## 10. 容器化

**一键起全环境（推荐）**：`cp .env.example .env` 改掉 `JWT_SECRET_KEY` 与
`JASYPT_ENCRYPTOR_PASSWORD`（compose 对这两个做了强制校验，不配直接报错），然后：

```bash
docker compose up -d --build     # app + PG 17，Flyway 自动建表初始化
docker compose logs -f app       # 看启动日志
docker compose down              # 停止；加 -v 连数据卷一起清
```

app 以 prod profile 跑（Swagger 关闭、Actuator 只留 health、连接与密钥全部环境变量注入且
不给默认值——缺了启动即失败，防止拿开发默认值连生产），`DB_URL` 指向 compose 网络里的 db。
`application-prod.yaml` 是生产模板：裸机部署时 `export DB_URL=... DB_USERNAME=... DB_PASSWORD=...
REDIS_HOST=... REDIS_PASSWORD=... JWT_SECRET_KEY=... JASYPT_ENCRYPTOR_PASSWORD=...` 后以
`SPRING_PROFILES_ACTIVE=prod,redis` 启动即可。prod 连已有数据的库时，Flyway 需要执行
`baseline` 把既有结构登记为基线，之后增量脚本照常管理。

**三个必填项的含义**：`REDIS_PASSWORD` 隔离 Redis（会话与缓存都在里面，弱密码等于会话可被窃取）；
`JWT_SECRET_KEY` 签发登录态（泄露等于任何人可伪造登录）；`JASYPT_ENCRYPTOR_PASSWORD`
解配置文件里的 `ENC()` 密文。

**反代部署与客户端 IP**：应用只在直连方是内网 / 回环地址时才信任 `X-Forwarded-For`，且取
**最右一段**（nginx 默认 `proxy_add_x_forwarded_for` 是"保留原值再追加"，客户端伪造的段排在
左侧）。两级防线：代码取最右段（不可伪造）+ 建议 nginx 用覆盖模式
`proxy_set_header X-Forwarded-For $remote_addr;`，双保险下日志与审计里的 IP 才可信。

**本地 SMTP 联调**：compose 内置 [Mailpit](https://github.com/axllent/mailpit) 收信容器——应用
发出去的邮件全部落进它，浏览器打开 `http://localhost:8025` 就能看到报文原文（含 MIME 结构）。
`.env` 里的 `MAIL_*` 已预填指向它，且 `MAIL_SMTP_AUTH / MAIL_SMTP_SSL / MAIL_SMTP_STARTTLS`
三项默认 false——Mailpit 的 1025 是明文 SMTP 且无认证，照抄真实服务商的默认值（465 SSL + 认证）
会握手失败，邮件全部 FAILED。想发真实外网邮箱：注释掉 compose 的 `mailpit` 服务，`.env` 里
`MAIL_*` 改成服务商参数（465 SSL 保持 auth=true + ssl=true；587 STARTTLS 用 auth=true +
ssl=false + starttls=true）。
SMTP 未配置或连不上不影响启动与其他功能，邮件记录状态会是 FAILED 并进入重试。

**单镜像方式**：

```bash
mvn clean package -DskipTests
docker build -t spring-vortex-demo .
docker run -p 8000:8000 -e DB_URL=... spring-vortex-demo
```

Dockerfile 是三阶段：Maven 构建 → jarmode 分层 → 运行时。日常改代码只影响 `application` 层，
镜像推送只剩一小层。

两个细节：

- **`extract --layers` 必须带 `--launcher`。** 不加的话 `spring-boot-loader` 层是空的，容器起不来。
  Boot 4 用的是 `-Djarmode=tools`，Boot 3 时代的 `layertools` 已废弃。
- **容器时区默认 UTC**，而 `LocalDateTime.now()` 按 JVM 时区落库，所以 ENTRYPOINT 里带了
  `-Duser.timezone=Asia/Shanghai`。删掉的话时间会差 8 小时。

## 11. 自检清单

```bash
# 编译 + 打包
mvn clean package -DskipTests

# 全量测试（Testcontainers 一次性库，无 Docker 自动跳过）
mvn test

# javadoc 规范（0 错 0 警告，BUILD SUCCESS 即达标）
mvn javadoc:javadoc -Ddoclint=all,-missing -Dmaven.javadoc.failOnWarnings=true

# 起服务后
curl localhost:8000/actuator/health          # status 应为 UP
curl -X POST localhost:8000/api/sys/login -H "Content-Type: application/json" \
     -d '{"username":"demo","password":"你的密码"}'    # data.tokenValue 即 token
curl -H "Authorization: <token>" localhost:8000/api/sys/dicts            # ["gender","user-status"]
curl -H "Authorization: <token>" localhost:8000/api/sys/me               # 角色 + 权限点合集
curl -H "Authorization: <token>" "localhost:8000/api/sys/users?current=1&size=10"
```

> 本机若配了 HTTP 代理，curl 打 localhost 会走代理导致连接失败，先
> `export no_proxy=localhost,127.0.0.1`。

推送到 GitHub 后 CI 会自动跑编译 + javadoc 校验（`.github/workflows/build.yml`），
本地没验过的这两项别急着推。
