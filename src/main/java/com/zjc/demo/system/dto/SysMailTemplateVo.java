package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * 邮件模板白名单视图：全字段都是模板元数据，无敏感列。
 *
 * <p>
 * {@code params} 由 Service 用 JsonMapper 反序列化后填充（Converter 侧忽略），
 * 所以用可变 class 而不是 record。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@Schema(description = "邮件模板视图")
public class SysMailTemplateVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键")
    private Long id;

    @Schema(description = "业务代码")
    private String templateCode;

    @Schema(description = "主题模板")
    private String subject;

    @Schema(description = "正文模板")
    private String content;

    @Schema(description = "正文类型：0 纯文本 / 1 HTML")
    private Integer contentType;

    @Schema(description = "参数声明")
    private List<MailParamDef> params;

    @Schema(description = "语言标识，* 表示不限")
    private String locale;

    @Schema(description = "是否启用：0 停用 / 1 启用")
    private Integer enabled;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
