package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 邮件发送记录列表视图：不含 params / attachments 大字段，列表页够用；
 * 详情走 {@link SysMailRecordDetailVo}。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@Schema(description = "邮件发送记录视图")
public class SysMailRecordVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键")
    private Long id;

    @Schema(description = "模板业务代码")
    private String templateCode;

    @Schema(description = "收件人，逗号分隔")
    private String toEmails;

    @Schema(description = "抄送，逗号分隔")
    private String ccEmails;

    @Schema(description = "密送，逗号分隔")
    private String bccEmails;

    @Schema(description = "渲染后的主题")
    private String subject;

    @Schema(description = "发送状态：0 待发送 / 1 已发送 / 2 发送失败")
    private Integer status;

    @Schema(description = "最近一次失败原因")
    private String failReason;

    @Schema(description = "已重试次数")
    private Integer retryCount;

    @Schema(description = "发送成功时间")
    private LocalDateTime sentTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;
}
