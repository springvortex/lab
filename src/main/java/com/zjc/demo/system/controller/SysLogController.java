package com.zjc.demo.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.converter.SysLogConverter;
import com.zjc.demo.system.dto.SysApiLogDetailVo;
import com.zjc.demo.system.dto.SysApiLogVo;
import com.zjc.demo.system.dto.SysAuditLogDetailVo;
import com.zjc.demo.system.dto.SysAuditLogVo;
import com.zjc.demo.system.dto.SysErrorLogDetailVo;
import com.zjc.demo.system.dto.SysErrorLogVo;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysAuditLog;
import com.zjc.demo.system.entity.SysErrorLog;
import com.zjc.demo.system.security.RequiresPermission;
import com.zjc.demo.system.service.SysApiLogService;
import com.zjc.demo.system.service.SysAuditLogService;
import com.zjc.demo.system.service.SysErrorLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日志管理接口：接口调用日志、报错日志与操作审计日志的分页查询和详情。
 *
 * <p>
 * 列表刻意不含大字段（请求头与出入参原文、堆栈、before/after 快照等），
 * 原文走详情接口；日志表靠 trace_id 与技术请求日志互相串联。入库前的
 * 脱敏与截断由 WebLogAspect / GlobalExceptionHandler 完成，查询侧不再处理。
 *
 * @author jiancai.zhong
 */
@RestController
@Tag(name = "日志管理", description = "sys_api_log / sys_error_log 查询")
public class SysLogController {

    @Resource
    private SysApiLogService sysApiLogService;

    @Resource
    private SysErrorLogService sysErrorLogService;

    @Resource
    private SysAuditLogService sysAuditLogService;

    @Resource
    private SysLogConverter sysLogConverter;

    /**
     * 分页查询接口调用日志。
     *
     * @param current    页码，从 1 开始
     * @param size       每页条数
     * @param traceId    链路 ID 精确匹配
     * @param username   操作人模糊匹配
     * @param uriKeyword 请求路径模糊匹配
     * @param httpStatus HTTP 状态码精确匹配
     * @param success    成功与否精确匹配
     * @param beginTime  请求时间下界（含）
     * @param endTime    请求时间上界（含）
     * @return 分页结果，不含请求头与出入参大字段
     */
    @GetMapping("/api/sys/logs/api")
    @RequiresPermission(RolePermission.SYS_LOG_QUERY)
    @Operation(summary = "分页查询接口调用日志")
    public ApiResponse<PageResult<SysApiLogVo>> apiPage(
            @RequestParam(defaultValue = "1") @Min(1) long current,
            @RequestParam(defaultValue = "10") @Min(1) long size,
            @RequestParam(required = false) @Size(max = 64) String traceId,
            @RequestParam(required = false) @Size(max = 64) String username,
            @RequestParam(required = false) @Size(max = 128) String uriKeyword,
            @RequestParam(required = false) Integer httpStatus,
            @RequestParam(required = false) Boolean success,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime beginTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {

        Page<SysApiLog> page = sysApiLogService.searchByCondition(new Page<>(current, size),
                traceId, username, uriKeyword, httpStatus, success, beginTime, endTime);
        Page<SysApiLogVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(sysLogConverter.toApiVoList(page.getRecords()));
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 查询接口调用日志详情。
     *
     * @param id 日志主键
     * @return 详情视图，含脱敏后的请求头与出入参原文
     */
    @GetMapping("/api/sys/logs/api/{id}")
    @RequiresPermission(RolePermission.SYS_LOG_QUERY)
    @Operation(summary = "接口调用日志详情")
    public ApiResponse<SysApiLogDetailVo> apiDetail(@PathVariable Long id) {
        return ApiResponse.success(sysLogConverter.toApiDetailVo(requireApiLog(id)));
    }

    /**
     * 分页查询报错日志。
     *
     * @param current     页码，从 1 开始
     * @param size        每页条数
     * @param traceId     链路 ID 精确匹配
     * @param username    操作人模糊匹配
     * @param errorSource 报错来源（SOURCE_SYSTEM / SOURCE_SECURITY）
     * @param keyword     异常消息模糊匹配
     * @param httpStatus  HTTP 状态码精确匹配
     * @param beginTime   报错时间下界（含）
     * @param endTime     报错时间上界（含）
     * @return 分页结果，不含堆栈与入参快照
     */
    @GetMapping("/api/sys/logs/error")
    @RequiresPermission(RolePermission.SYS_LOG_QUERY)
    @Operation(summary = "分页查询报错日志")
    public ApiResponse<PageResult<SysErrorLogVo>> errorPage(
            @RequestParam(defaultValue = "1") @Min(1) long current,
            @RequestParam(defaultValue = "10") @Min(1) long size,
            @RequestParam(required = false) @Size(max = 64) String traceId,
            @RequestParam(required = false) @Size(max = 64) String username,
            @RequestParam(required = false) @Size(max = 32) String errorSource,
            @RequestParam(required = false) @Size(max = 128) String keyword,
            @RequestParam(required = false) Integer httpStatus,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime beginTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {

        Page<SysErrorLog> page = sysErrorLogService.searchByCondition(new Page<>(current, size),
                traceId, username, errorSource, keyword, httpStatus, beginTime, endTime);
        Page<SysErrorLogVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(sysLogConverter.toErrorVoList(page.getRecords()));
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 查询报错日志详情。
     *
     * @param id 日志主键
     * @return 详情视图，含堆栈、入参快照与主机信息
     */
    @GetMapping("/api/sys/logs/error/{id}")
    @RequiresPermission(RolePermission.SYS_LOG_QUERY)
    @Operation(summary = "报错日志详情")
    public ApiResponse<SysErrorLogDetailVo> errorDetail(@PathVariable Long id) {
        return ApiResponse.success(sysLogConverter.toErrorDetailVo(requireErrorLog(id)));
    }

    /**
     * 取接口日志记录，不存在时抛 404。
     *
     * @param id 日志主键
     * @return 日志实体
     * @throws BusinessException 记录不存在抛 404
     */
    private SysApiLog requireApiLog(Long id) {
        SysApiLog entity = sysApiLogService.getById(id);
        if (entity == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        return entity;
    }

    /**
     * 取报错日志记录，不存在时抛 404。
     *
     * @param id 日志主键
     * @return 日志实体
     * @throws BusinessException 记录不存在抛 404
     */
    private SysErrorLog requireErrorLog(Long id) {
        SysErrorLog entity = sysErrorLogService.getById(id);
        if (entity == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        return entity;
    }
    /**
     * 分页查询操作审计日志。
     *
     * @param current    页码，从 1 开始
     * @param size       每页条数
     * @param username   操作人模糊匹配
     * @param objectType 对象类型精确匹配（如 SysUser / SysMailTemplate）
     * @param action     动作类型精确匹配（CREATE / UPDATE / DELETE / KICK）
     * @param success    成功与否精确匹配（0 含越权与非法操作）
     * @param beginTime  操作时间下界（含）
     * @param endTime    操作时间上界（含）
     * @return 分页结果，不含 before / after 快照大字段
     */
    @GetMapping("/api/sys/logs/audit")
    @RequiresPermission(RolePermission.SYS_LOG_QUERY)
    @Operation(summary = "分页查询操作审计日志")
    public ApiResponse<PageResult<SysAuditLogVo>> auditPage(
            @RequestParam(defaultValue = "1") @Min(1) long current,
            @RequestParam(defaultValue = "10") @Min(1) long size,
            @RequestParam(required = false) @Size(max = 64) String username,
            @RequestParam(required = false) @Size(max = 64) String objectType,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) Integer success,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime beginTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {

        Page<SysAuditLog> page = sysAuditLogService.searchByCondition(new Page<>(current, size),
                username, objectType, action, success, beginTime, endTime);
        Page<SysAuditLogVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(sysLogConverter.toAuditVoList(page.getRecords()));
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 查询操作审计日志详情，含 before / after 快照原文（脱敏后的 JSON）。
     *
     * @param id 日志主键
     * @return 详情视图
     */
    @GetMapping("/api/sys/logs/audit/{id}")
    @RequiresPermission(RolePermission.SYS_LOG_QUERY)
    @Operation(summary = "操作审计日志详情")
    public ApiResponse<SysAuditLogDetailVo> auditDetail(@PathVariable Long id) {
        SysAuditLog log = sysAuditLogService.getById(id);
        if (log == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        return ApiResponse.success(sysLogConverter.toAuditDetailVo(log));
    }

}
