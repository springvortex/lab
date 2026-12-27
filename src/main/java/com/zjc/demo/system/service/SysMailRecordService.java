package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.dto.SysMailRecordDetailVo;
import com.zjc.demo.system.dto.SysMailRecordVo;
import com.zjc.demo.system.entity.SysMailRecord;

/**
 * 邮件发送记录业务服务：记录落库、状态更新与查询。
 * 发送编排（校验、渲染、SMTP）在 {@link MailSendService} / {@link MailAsyncSender}，
 * 本层只管记录本身。
 *
 * @author jiancai.zhong
 */
public interface SysMailRecordService extends IService<SysMailRecord> {

    /**
     * 分页查询发送记录：按模板 / 状态 / 收件人过滤。
     *
     * @param page        分页参数
     * @param templateCode 模板代码，不传不过滤
     * @param status      状态，不传不过滤
     * @param receiver    收件人关键字（like），不传不过滤
     * @return 分页结果
     */
    IPage<SysMailRecord> searchByCondition(Page<SysMailRecord> page, String templateCode, Integer status,
            String receiver);

    /**
     * 记录转列表视图（Converter 委托，Controller 不直接依赖 Converter）。
     *
     * @param record 记录实体
     * @return 列表视图
     */
    SysMailRecordVo toVo(SysMailRecord record);

    /**
     * 记录转详情视图：params / attachments 的 jsonb 快照反序列化后填充。
     *
     * @param record 记录实体
     * @return 详情视图
     */
    SysMailRecordDetailVo toDetailVo(SysMailRecord record);
}
