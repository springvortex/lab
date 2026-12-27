package com.zjc.demo.system.service;

import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.UserImportResultVo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户导入导出业务服务：从 Controller 拆出的 Excel 批量处理逻辑
 * （逐行校验、文件内与库内查重、批量入库、全量导出）。
 *
 * @author jiancai.zhong
 */
public interface SysUserImportExportService {

    /**
     * 导入用户 Excel：逐行校验，文件内与库内重复都提前拦截，合法行批量入库（BCrypt 加密）。
     *
     * <p>
     * 不做「整批全有或全无」：失败行收集进结果明细返回，其余行照常入库，导入体验更好；
     * 防重复提交由 Controller 的 {@code @RepeatSubmit} 承担。
     *
     * @param file 上传的 xlsx（multipart 字段名固定 file，表头与 SysUserImportRow 一致）
     * @return 总行数、成功行数与失败行明细
     * @throws IOException 文件读取失败
     * @throws BusinessException 空文件抛 400；并发唯一键冲突抛 409
     */
    UserImportResultVo importUsers(MultipartFile file) throws IOException;

    /**
     * 导出用户 Excel：按分页查询的同一条件全量拉取（不分页），行转导出模型后写响应流。
     * 导出是重操作，限流由 Controller 的 {@code @RateLimit} 承担；注意本方法返回
     * {@code void}（响应体是文件流），接口日志的返回值列为空属预期。
     *
     * @param response 响应，Excel 直接写入
     * @param keyword  登录名 / 昵称 / 手机号关键字，不传不过滤
     * @param status   状态，不传不过滤
     * @param deptId   部门主键，不传不过滤
     * @throws IOException 响应流写入失败
     */
    void export(HttpServletResponse response, String keyword, Integer status, Long deptId) throws IOException;
}
