package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.MailTemplateDto;
import com.zjc.demo.system.dto.SysMailTemplateVo;
import com.zjc.demo.system.entity.SysMailTemplate;

/**
 * 邮件模板业务服务：模板 CRUD 与按代码取模板。
 * 业务逻辑（contentType 校验、params 序列化、唯一键冲突转 409）都在本层，Controller 保持薄壳。
 *
 * @author jiancai.zhong
 */
public interface SysMailTemplateService extends IService<SysMailTemplate> {

    /**
     * 取模板记录，不存在时抛 404（Controller 路由层统一口径）。
     *
     * @param id 主键
     * @return 模板实体
     * @throws BusinessException 记录不存在抛 404
     */
    SysMailTemplate requireById(Long id);

    /**
     * 实体转白名单视图：params 的 jsonb 字符串反序列化为结构化参数声明后填充。
     *
     * @param entity 模板实体
     * @return 视图
     */
    SysMailTemplateVo toVoWithParams(SysMailTemplate entity);

    /**
     * 按业务代码取模板（只取未删除行，逻辑删除由 MP 过滤）。
     *
     * @param code 业务代码
     * @return 模板实体，不存在返回 {@code null}
     */
    SysMailTemplate getByCode(String code);

    /**
     * 分页查询模板：按代码 / 主题模糊过滤，可按启停过滤。
     *
     * @param page    分页参数
     * @param keyword 代码 / 主题关键字，不传不过滤
     * @param enabled 启停状态，不传不过滤
     * @return 分页结果
     */
    IPage<SysMailTemplate> searchByCondition(Page<SysMailTemplate> page, String keyword, Integer enabled);

    /**
     * 新增模板：校验正文类型，params 序列化后落 jsonb，locale 填默认值。
     *
     * @param dto 入参
     * @return 新记录主键
     * @throws BusinessException 正文类型非法抛 400；template_code 已存在抛 409
     */
    Long createFrom(MailTemplateDto dto);

    /**
     * 修改模板：覆盖既有行，口径同新增。
     *
     * @param id  主键
     * @param dto 入参
     * @throws BusinessException 记录不存在抛 404；正文类型非法抛 400；code 冲突抛 409
     */
    void updateFrom(Long id, MailTemplateDto dto);
}
