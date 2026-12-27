package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import com.zjc.demo.core.typehandler.PgJsonbTypeHandler;
import java.io.Serial;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 邮件发送记录实体，对应 {@code public.sys_mail_record} 表。
 *
 * <p>
 * 每次发送一条：先落 {@code PENDING}，异步投递后置 {@code SENT / FAILED}。
 * {@code params} 与 {@code attachments} 是 jsonb 快照（字符串落库），失败重发时回放；
 * 渲染后的正文不落库——按模板可随时重渲染，避免大 HTML 撑表。
 * 收件人是逗号分隔字符串（存取都对齐 SMTP 多地址语义，查询用 like）。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@TableName(value = "sys_mail_record", autoResultMap = true)
public class SysMailRecord extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 发送时使用的模板代码（冗余，便于按模板统计）。
     */
    private String templateCode;

    /**
     * 收件人，多个逗号分隔。
     */
    private String toEmails;

    /**
     * 抄送，多个逗号分隔，可空。
     */
    private String ccEmails;

    /**
     * 密送，多个逗号分隔，可空。
     */
    private String bccEmails;

    /**
     * 渲染后的主题快照。
     */
    private String subject;

    /**
     * 发送入参快照 JSON（jsonb 列以字符串落库）。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String params;

    /**
     * 附件引用快照 JSON：[{"name","path","size"}]。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String attachments;

    /**
     * 发送状态：0 待发送 / 1 已发送 / 2 发送失败，见 MailStatus。
     */
    private Integer status;

    /**
     * 最近一次失败原因（SMTP 异常摘要），成功后清空。
     */
    private String failReason;

    /**
     * 已被重试任务重新投递的次数。
     */
    private Integer retryCount;

    /**
     * 发送成功时间。
     */
    private LocalDateTime sentTime;

    /**
     * 发送耗时（毫秒），含 SMTP 会话。
     */
    private Integer costMs;
}
