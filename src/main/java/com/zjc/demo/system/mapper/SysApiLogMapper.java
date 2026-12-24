package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysApiLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 接口调用日志 Mapper。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysApiLogMapper extends BaseMapper<SysApiLog> {
}
