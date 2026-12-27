package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serial;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;

/**
 * 邮件发送记录详情视图：继承列表视图，多 params / attachments 快照与耗时，
 * 排查「为什么没收到邮件 / 重发参数是什么」看这一条。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@Schema(description = "邮件发送记录详情")
public class SysMailRecordDetailVo extends SysMailRecordVo {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "发送入参快照")
    private Map<String, Object> params;

    @Schema(description = "附件快照")
    private List<MailAttachmentRef> attachments;

    @Schema(description = "发送耗时（毫秒）")
    private Integer costMs;
}
