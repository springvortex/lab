package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysMailRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 邮件发送记录 Mapper：继承 MP BaseMapper。重试扫描、状态统计走
 * Wrapper 查询即可，不需要自定义 SQL。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysMailRecordMapper extends BaseMapper<SysMailRecord> {
}
