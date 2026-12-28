package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.common.util.SqlLikeEscape;
import com.zjc.demo.common.constant.system.MailContentType;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.converter.SysMailTemplateConverter;
import com.zjc.demo.system.dto.MailParamDef;
import com.zjc.demo.system.dto.MailTemplateDto;
import com.zjc.demo.system.dto.SysMailTemplateVo;
import com.zjc.demo.system.entity.SysMailTemplate;
import com.zjc.demo.system.mapper.SysMailTemplateMapper;
import com.zjc.demo.system.service.SysMailTemplateService;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 邮件模板业务服务实现。流程与口径见 {@link SysMailTemplateService}；
 * params 用 JsonMapper 序列化落 jsonb，template_code 撞唯一索引就转 409。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Service
public class SysMailTemplateServiceImpl extends ServiceImpl<SysMailTemplateMapper, SysMailTemplate>
        implements SysMailTemplateService {

    private static final TypeReference<List<MailParamDef>> PARAMS_LIST = new TypeReference<>() {
    };

    private final JsonMapper jsonMapper;

    private final SysMailTemplateConverter converter;

    public SysMailTemplateServiceImpl(JsonMapper jsonMapper, SysMailTemplateConverter converter) {
        this.jsonMapper = jsonMapper;
        this.converter = converter;
    }

    /**
     * 取模板记录，不存在抛 404。
     *
     * @param id 主键
     * @return 模板实体
     */
    @Override
    public SysMailTemplate requireById(Long id) {
        SysMailTemplate entity = getById(id);
        if (entity == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        return entity;
    }

    /**
     * 实体转视图：params 反序列化为结构化声明；快照脏了降级为 null，不影响其余字段展示。
     *
     * @param entity 模板实体
     * @return 视图
     */
    @Override
    public SysMailTemplateVo toVoWithParams(SysMailTemplate entity) {
        SysMailTemplateVo vo = converter.toVo(entity);
        if (StringUtils.hasText(entity.getParams())) {
            try {
                vo.setParams(jsonMapper.readValue(entity.getParams(), PARAMS_LIST));
            } catch (Exception e) {
                log.warn("模板参数声明解析失败，降级为空: id={}, params={}", entity.getId(), entity.getParams(), e);
            }
        }
        return vo;
    }

    /**
     * 按代码取模板：{@code getOne} 在唯一索引保证下不会多行。
     *
     * @param code 业务代码
     * @return 模板实体或 {@code null}
     */
    @Override
    public SysMailTemplate getByCode(String code) {
        return getOne(new LambdaQueryWrapper<SysMailTemplate>()
                .eq(SysMailTemplate::getTemplateCode, code));
    }

    /**
     * 分页查询：keyword 模糊匹配代码或主题，enabled 精确过滤。
     *
     * @param page    分页参数
     * @param keyword 关键字
     * @param enabled 启停状态
     * @return 分页结果
     */
    @Override
    public IPage<SysMailTemplate> searchByCondition(Page<SysMailTemplate> page, String keyword, Integer enabled) {
        return page(page, new LambdaQueryWrapper<SysMailTemplate>()
                .and(StringUtils.hasText(keyword), w -> w.like(SysMailTemplate::getTemplateCode, SqlLikeEscape.escape(keyword))
                        .or().like(SysMailTemplate::getSubject, SqlLikeEscape.escape(keyword)))
                .eq(enabled != null, SysMailTemplate::getEnabled, enabled)
                .orderByDesc(SysMailTemplate::getCreateTime));
    }

    /**
     * 新增模板：params 空列表也落 JSON 数组（保持列语义一致），locale 固定 *（v1 预留）。
     *
     * @param dto 入参
     * @return 新记录主键
     */
    /**
     * 正文类型校验：{@code MailContentType.isValid} 拒绝 0/1 之外的值——
     * 字典取值在入口收敛，非法值 400 而不是静默落到渲染分支判断之外。
     *
     * @param dto 模板入参
     * @return 校验通过的正文类型值
     * @throws BusinessException 取值非法抛 400
     */
    private int requireValidContentType(MailTemplateDto dto) {
        int contentType = dto.effectiveContentType();
        if (!MailContentType.isValid(contentType)) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                    "正文类型非法，可选：" + MailContentType.describeAll(),
                    "error.mail.contentType.invalid");
        }
        return contentType;
    }

    @Override
    public Long createFrom(MailTemplateDto dto) {
        int contentType = requireValidContentType(dto);
        SysMailTemplate entity = converter.toEntity(dto);
        entity.setContentType(contentType);
        entity.setParams(jsonMapper.writeValueAsString(dto.params() == null ? List.of() : dto.params()));
        entity.setLocale("*");
        if (entity.getEnabled() == null) {
            entity.setEnabled(1);
        }
        try {
            save(entity);
        } catch (DuplicateKeyException e) {
            log.warn("新增邮件模板失败，代码已存在: templateCode={}", dto.templateCode(), e);
            throw new BusinessException(ApiResponseConstant.CONFLICT.code(),
                    "模板代码「" + dto.templateCode() + "」已存在", "error.mail.template.exists", dto.templateCode());
        }
        return entity.getId();
    }

    /**
     * 修改模板：不存在 404，code 撞唯一索引转 409。
     *
     * @param id  主键
     * @param dto 入参
     */
    @Override
    public void updateFrom(Long id, MailTemplateDto dto) {
        SysMailTemplate existing = getById(id);
        if (existing == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        converter.updateEntity(dto, existing);
        existing.setContentType(requireValidContentType(dto));
        existing.setParams(jsonMapper.writeValueAsString(dto.params() == null ? List.of() : dto.params()));
        try {
            if (!updateById(existing)) {
                throw new BusinessException(ApiResponseConstant.CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            log.warn("修改邮件模板失败，代码已存在: id={}, templateCode={}", id, dto.templateCode(), e);
            throw new BusinessException(ApiResponseConstant.CONFLICT.code(),
                    "模板代码「" + dto.templateCode() + "」已存在", "error.mail.template.exists", dto.templateCode());
        }
    }
}
