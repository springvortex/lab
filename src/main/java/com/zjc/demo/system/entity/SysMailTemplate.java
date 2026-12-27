package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import com.zjc.demo.core.typehandler.PgJsonbTypeHandler;
import java.io.Serial;
import lombok.Getter;
import lombok.Setter;

/**
 * 邮件模板实体，对应 {@code public.sys_mail_template} 表。
 *
 * <p>
 * {@code params} 是参数声明数组的 JSON（jsonb 列以字符串落库）：
 * {@code [{"name":"username","desc":"用户名","required":true}]}。发送时
 * {@code MailParamValidator} 按这份声明校验入参——缺少必填或传入未声明参数都拒绝。
 * 模板正文由 Thymeleaf {@code StringTemplateResolver} 直接渲染，不需要文件资源。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@TableName(value = "sys_mail_template", autoResultMap = true)
public class SysMailTemplate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 业务代码，如 WELCOME / VERIFY_CODE，未删除行唯一。
     */
    private String templateCode;

    /**
     * 主题模板，支持 {@code ${param}} 变量。
     */
    private String subject;

    /**
     * 正文模板，Thymeleaf 语法。
     */
    private String content;

    /**
     * 正文类型：0 纯文本 / 1 HTML，见 MailContentType。
     */
    private Integer contentType;

    /**
     * 参数声明数组 JSON（jsonb 列以字符串落库）。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String params;

    /**
     * 语言标识，v1 预留不启用，* 表示不限。
     */
    private String locale;

    /**
     * 是否启用：0 停用 / 1 启用，停用后拒绝发送。
     */
    private Integer enabled;

    /**
     * 备注。
     */
    private String remark;
}
