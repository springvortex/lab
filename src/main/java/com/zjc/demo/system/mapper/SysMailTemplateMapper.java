package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysMailTemplate;
import org.apache.ibatis.annotations.Mapper;

/**
 * 邮件模板 Mapper：继承 MP BaseMapper，通用 CRUD 直接够用；
 * 模板量小（几十条级），不需要自定义 SQL。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysMailTemplateMapper extends BaseMapper<SysMailTemplate> {
}
