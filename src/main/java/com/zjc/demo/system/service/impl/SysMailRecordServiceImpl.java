package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.converter.SysMailRecordConverter;
import com.zjc.demo.system.dto.MailAttachmentRef;
import com.zjc.demo.system.dto.SysMailRecordDetailVo;
import com.zjc.demo.system.dto.SysMailRecordVo;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.mapper.SysMailRecordMapper;
import com.zjc.demo.system.service.SysMailRecordService;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 邮件发送记录业务服务实现。查询口径见 {@link SysMailRecordService}；
 * jsonb 快照反序列化失败时降级为 null（记录还要能看，不能因为快照脏了打不开），
 * 原始 JSON 仍在实体里可查。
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

    private final JsonMapper jsonMapper;

    private final SysMailRecordConverter converter;

    public SysMailRecordServiceImpl(JsonMapper jsonMapper, SysMailRecordConverter converter) {
        this.jsonMapper = jsonMapper;
        this.converter = converter;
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
                .like(StringUtils.hasText(receiver), SysMailRecord::getToEmails, receiver)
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
            vo.setParams(jsonMapper.readValue(record.getParams(), PARAMS_MAP));
        }
        if (StringUtils.hasText(record.getAttachments())) {
            vo.setAttachments(jsonMapper.readValue(record.getAttachments(), ATTACHMENT_LIST));
        }
        return vo;
    }
}
