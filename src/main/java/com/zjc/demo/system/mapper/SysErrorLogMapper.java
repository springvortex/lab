package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysErrorLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 报错日志 Mapper。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysErrorLogMapper extends BaseMapper<SysErrorLog> {
}
