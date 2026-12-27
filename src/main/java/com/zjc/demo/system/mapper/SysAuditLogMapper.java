package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysAuditLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 操作审计日志 Mapper。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysAuditLogMapper extends BaseMapper<SysAuditLog> {
}
