package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.common.util.SqlLikeEscape;
import com.zjc.demo.system.converter.SysMailRecordConverter;
import com.zjc.demo.system.dto.MailAttachmentRef;
import com.zjc.demo.system.dto.MailParamDef;
import com.zjc.demo.system.dto.SysMailRecordDetailVo;
import com.zjc.demo.system.dto.SysMailRecordVo;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.mapper.SysMailRecordMapper;
import com.zjc.demo.system.service.SysMailRecordService;
import com.zjc.demo.system.service.SysMailTemplateService;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 邮件发送记录业务服务实现。查询口径见 {@link SysMailRecordService}；
 * jsonb 快照反序列化失败时详情对应字段降级为 null（记录还要能看，不能因为快照脏了
 * 打不开），原始 JSON 仍在实体里可查。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Service
public class SysMailRecordServiceImpl extends ServiceImpl<SysMailRecordMapper, SysMailRecord>
        implements SysMailRecordService {

    private static final TypeReference<Map<String, Object>> PARAMS_MAP = new TypeReference<>() {
    };

    private static final TypeReference<List<MailAttachmentRef>> ATTACHMENT_LIST = new TypeReference<>() {
    };

    /**
     * 敏感参数掩码占位，与 MailAsyncSender 落库掩码一致。
     */
    private static final String MASK = "***";

    private final JsonMapper jsonMapper;

    private final SysMailRecordConverter converter;

    private final SysMailTemplateService templateService;

    public SysMailRecordServiceImpl(JsonMapper jsonMapper, SysMailRecordConverter converter,
            SysMailTemplateService templateService) {
        this.jsonMapper = jsonMapper;
        this.converter = converter;
        this.templateService = templateService;
    }

    /**
     * 分页查询：templateCode 精确、status 精确、receiver 对收件人列 like（逗号分隔串的常规查法）。
     *
     * @param page        分页参数
     * @param templateCode 模板代码
     * @param status      状态
     * @param receiver    收件人关键字
     * @return 分页结果
     */
    @Override
    public IPage<SysMailRecord> searchByCondition(Page<SysMailRecord> page, String templateCode, Integer status,
            String receiver) {
        return page(page, new LambdaQueryWrapper<SysMailRecord>()
                .eq(StringUtils.hasText(templateCode), SysMailRecord::getTemplateCode, templateCode)
                .eq(status != null, SysMailRecord::getStatus, status)
                .like(StringUtils.hasText(receiver), SysMailRecord::getToEmails, SqlLikeEscape.escape(receiver))
                .orderByDesc(SysMailRecord::getCreateTime));
    }

    /**
     * 记录转列表视图（Converter 委托）。
     *
     * @param record 记录实体
     * @return 列表视图
     */
    @Override
    public SysMailRecordVo toVo(SysMailRecord record) {
        return converter.toVo(record);
    }

    /**
     * 记录转详情视图：jsonb 快照反序列化；params 列为空（无参模板）时保持 null。
     *
     * @param record 记录实体
     * @return 详情视图
     */
    @Override
    public SysMailRecordDetailVo toDetailVo(SysMailRecord record) {
        SysMailRecordDetailVo vo = converter.toDetailVo(record);
        if (StringUtils.hasText(record.getParams())) {
            try {
                vo.setParams(maskSecretParams(record));
            } catch (Exception e) {
                log.warn("params 快照解析失败，详情降级为 null: recordId={}", record.getId(), e);
            }
        }
        if (StringUtils.hasText(record.getAttachments())) {
            try {
                vo.setAttachments(jsonMapper.readValue(record.getAttachments(), ATTACHMENT_LIST));
            } catch (Exception e) {
                log.warn("attachments 快照解析失败，详情降级为 null: recordId={}", record.getId(), e);
            }
        }
        return vo;
    }

    /**
     * 详情出口的 params 脱敏：模板声明了 {@code secret} 的参数一律掩码后返回——
     * 无论记录是终态（落库已掩码，幂等）还是 PENDING / FAILED（库里仍是渲染原值）。
     *
     * <p>
     * 模板已被删除时保守置 null：secret 声明随模板丢失，宁可少给不可泄露。
     * 声明 JSON 脏数据降级为空集合（不掩码），与投递侧的降级口径一致。
     *
     * @param record 记录实体
     * @return 脱敏后的参数 Map，无 params 或保守置空时为 null
     */
    private Map<String, Object> maskSecretParams(SysMailRecord record) {
        Map<String, Object> params = jsonMapper.readValue(record.getParams(), PARAMS_MAP);
        if (params == null) {
            return null;
        }
        List<MailParamDef> defs = secretDefs(record.getTemplateCode());
        if (defs == null) {
            // 模板已被删除：secret 声明随模板丢失，宁可少给不可泄露
            return null;
        }
        for (MailParamDef def : defs) {
            if (params.containsKey(def.name())) {
                params.put(def.name(), MASK);
            }
        }
        return params;
    }

    /**
     * 按模板代码解析 secret 参数声明：模板缺失返回 null（调用方保守置空），
     * 声明 JSON 脏数据返回空列表（不掩码）。
     *
     * @param templateCode 模板代码
     * @return secret 参数声明，模板不存在返回 null
     */
    private List<MailParamDef> secretDefs(String templateCode) {
        var template = templateService.getByCode(templateCode);
        if (template == null || !StringUtils.hasText(template.getParams())) {
            return template == null ? null : List.of();
        }
        try {
            return jsonMapper.readValue(template.getParams(),
                    new TypeReference<List<MailParamDef>>() {
                    }).stream().filter(d -> Boolean.TRUE.equals(d.secret())).toList();
        } catch (Exception e) {
            log.warn("模板参数声明解析失败，出口掩码跳过: templateCode={}", templateCode, e);
            return List.of();
        }
    }
}
