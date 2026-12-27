package com.zjc.demo.system.controller;

import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.ratelimit.RepeatSubmit;
import com.zjc.demo.system.dto.FileVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件上传下载示例：本地磁盘存储的最小可用实现。
 *
 * <p>
 * 示例口径：文件存 {@code app.file.upload-dir}（默认 {@code ./data/uploads}）按
 * {@code yyyyMM} 分目录，服务端重命名为 UUID + 白名单扩展名（防上传恶意脚本与同名覆盖）；
 * 下载按存储名回读。生产要接 OSS / MinIO 时替换本类即可，前端契约（上传返回 url、
 * 下载走 GET）不变。挂了 {@code @RepeatSubmit} 演示防重复提交。
 *
 * @author jiancai.zhong
 */
@RestController
@Slf4j
@Tag(name = "文件示例", description = "本地磁盘上传 / 下载（示例模块）")
public class FileController {

    /**
     * 扩展名白名单：示例覆盖图片 / 文档 / 压缩包，fork 按业务增删。
     */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "gif", "webp", "pdf", "txt", "csv", "xlsx", "xls", "doc", "docx", "zip");

    /**
     * 文件头（magic bytes）白名单：扩展名可伪造，写入前比对文件头字节，
     * 防止把可执行脚本 / HTML 改名成白名单扩展名上传。
     * 文本类（txt/csv/md）无固定文件头，跳过 magic 校验，由扩展名白名单兜底。
     */
    private static final Map<String, List<byte[]>> MAGIC_HEADERS = Map.ofEntries(
            Map.entry("jpg", List.of(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})),
            Map.entry("jpeg", List.of(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})),
            Map.entry("png", List.of(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A})),
            Map.entry("gif", List.of(new byte[]{0x47, 0x49, 0x46, 0x38})),
            Map.entry("webp", List.of(new byte[]{0x52, 0x49, 0x46, 0x46})),
            Map.entry("pdf", List.of(new byte[]{0x25, 0x50, 0x44, 0x46})),
            Map.entry("xlsx", List.of(new byte[]{0x50, 0x4B, 0x03, 0x04})),
            Map.entry("xls", List.of(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0})),
            Map.entry("doc", List.of(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0})),
            Map.entry("docx", List.of(new byte[]{0x50, 0x4B, 0x03, 0x04})),
            Map.entry("zip", List.of(new byte[]{0x50, 0x4B, 0x03, 0x04})));

    /**
     * 存储名校验：UUID + 扩展名之外的输入一律拒绝。
     */
    private static final Pattern STORED_NAME_PATTERN = Pattern.compile("[A-Za-z0-9._-]+");

    /**
     * 日期目录校验：固定 {@code yyyyMM} 六位数字。
     */
    private static final Pattern DATE_DIR_PATTERN = Pattern.compile("\\d{6}");

    /**
     * 月份目录格式。
     */
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyyMM");

    /**
     * 上传根目录，相对应用工作目录；容器部署挂 volume 到该目录。
     */
    @Value("${app.file.upload-dir:./data/uploads}")
    private String uploadDir;

    /**
     * 上传文件：白名单扩展名校验，存储名 UUID 化，返回下载地址。
     *
     * @param file 上传文件（multipart 表单字段名固定 file）
     * @return 存储名、下载地址与大小
     * @throws BusinessException 空文件或类型不在白名单抛 400；磁盘写入失败抛 500
     */
    @PostMapping("/api/files")
    @RepeatSubmit(intervalSeconds = 2)
    @Operation(summary = "上传文件")
    public ApiResponse<FileVo> upload(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "请选择要上传的文件");
        }
        String extension = extensionOf(file.getOriginalFilename());
        if (extension == null || !ALLOWED_EXTENSIONS.contains(extension)) {
            String allowed = String.join("、", ALLOWED_EXTENSIONS.stream().sorted().toList());
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                    "不支持的文件类型，允许：" + allowed,
                    "error.file.extension", allowed);
        }
        validateMagicBytes(file, extension);

        String monthDir = MONTH_FORMAT.format(LocalDate.now());
        String storedName = UUID.randomUUID() + "." + extension;
        try {
            Path target = Path.of(uploadDir, monthDir);
            Files.createDirectories(target);
            Files.copy(file.getInputStream(), target.resolve(storedName));
        } catch (IOException e) {
            log.error("文件写入失败: dir={}", uploadDir, e);
            throw new BusinessException(ApiResponseConstant.INTERNAL_ERROR.code(), "文件保存失败，请稍后再试");
        }
        log.info("文件上传成功: storedName={}, size={}", storedName, file.getSize());
        return ApiResponse.success(new FileVo(storedName, "/api/files/" + monthDir + "/" + storedName, file.getSize()));
    }

    /**
     * 下载文件：两段路径（月份目录 / 存储名）均过白名单 + 规范化双重校验防路径穿越。
     *
     * @param monthDir 月份目录（yyyyMM）
     * @param name     存储名
     * @return 文件流，attachment 下载
     * @throws BusinessException 路径非法或文件不存在抛 400 / 404
     */
    @GetMapping("/api/files/{monthDir}/{name}")
    @Operation(summary = "下载文件")
    public ResponseEntity<Resource> download(@PathVariable String monthDir, @PathVariable String name) {
        if (!DATE_DIR_PATTERN.matcher(monthDir).matches() || !STORED_NAME_PATTERN.matcher(name).matches()
                || name.contains("..")) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "非法的文件路径");
        }

        // 双保险：resolve 后规范化，逃出根目录一律拒绝
        Path base = Path.of(uploadDir).toAbsolutePath().normalize();
        Path target = base.resolve(monthDir).resolve(name).normalize();
        if (!target.startsWith(base) || !Files.exists(target)) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }

        Resource resource = new FileSystemResource(target);
        MediaType mediaType = MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM);
        ContentDisposition disposition = ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(mediaType).header(HttpHeaders.CONTENT_DISPOSITION,
                disposition.toString()).body(resource);
    }

    /**
     * 取小写扩展名，无扩展名返回 {@code null}。
     *
     * @param originalName 原始文件名
     * @return 小写扩展名或 {@code null}
     */
    private String extensionOf(String originalName) {
        if (!StringUtils.hasText(originalName)) {
            return null;
        }
        int dotIndex = originalName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == originalName.length() - 1) {
            return null;
        }
        return originalName.substring(dotIndex + 1).toLowerCase();
    }

    /**
     * 文件头 magic bytes 校验：扩展名可伪造，比对内容前若干字节与该扩展名的
     * 已知文件头，不符抛 400。文本类（txt/csv/md）无固定文件头跳过校验。
     * 读取是 {@code InputStream} 的顺序读取（流刚打开、后续落盘重新获取流），
     * 不影响后续写文件。
     *
     * @param file      上传文件
     * @param extension 小写扩展名
     * @throws BusinessException 内容与扩展名不符抛 400
     */
    private void validateMagicBytes(MultipartFile file, String extension) {
        List<byte[]> allowedHeaders = MAGIC_HEADERS.get(extension);
        if (allowedHeaders == null || allowedHeaders.isEmpty()) {
            return;
        }
        byte[] header;
        try (var input = file.getInputStream()) {
            header = input.readNBytes(8);
        } catch (IOException e) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "文件读取失败",
                    "error.file.read");
        }
        for (byte[] magic : allowedHeaders) {
            if (startsWith(header, magic)) {
                return;
            }
        }
        throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                "文件内容与扩展名不符", "error.file.magic");
    }

    /**
     * 判断文件头字节序列是否以给定 magic 开头。
     *
     * @param header 文件头字节
     * @param magic  期望的 magic bytes
     * @return 匹配返回 {@code true}
     */
    private boolean startsWith(byte[] header, byte[] magic) {
        if (header.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (header[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }
}
