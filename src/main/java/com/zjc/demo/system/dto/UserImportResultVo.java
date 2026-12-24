package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Excel 导入结果（{@code POST /api/sys/users/import} 的返回）。
 *
 * @param total        解析出的总行数
 * @param successCount 成功入库行数
 * @param failures     失败行明细（行号从 1 起，对应文件数据行）
 * @author jiancai.zhong
 */
@Schema(description = "用户 Excel 导入结果")
public record UserImportResultVo(
        @Schema(description = "解析总行数") int total,
        @Schema(description = "成功入库行数") int successCount,
        @Schema(description = "失败行明细") List<FailureRow> failures) {

    /**
     * 单条失败行：文件行号 + 登录名 + 原因，前端直接渲染成错误清单。
     *
     * @param rowNo    文件数据行号，从 1 起
     * @param username 登录名（可能为空）
     * @param reason   失败原因
     */
    @Schema(description = "失败行明细")
    public record FailureRow(
            @Schema(description = "文件数据行号，从 1 起") int rowNo,
            @Schema(description = "登录名") String username,
            @Schema(description = "失败原因") String reason) {
    }
}
