package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 文件上传结果。
 *
 * @param storedName 服务端存储名（uuid + 扩展名），下载路径的最后一段
 * @param url        下载地址（相对路径，按部署域名拼前缀）
 * @param size       文件字节数
 * @author jiancai.zhong
 */
@Schema(description = "文件上传结果")
public record FileVo(
        @Schema(description = "服务端存储名") String storedName,
        @Schema(description = "下载地址") String url,
        @Schema(description = "文件字节数") long size) {
}
