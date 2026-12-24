package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.mapper.SysApiLogMapper;
import com.zjc.demo.system.service.SysApiLogService;
import org.springframework.stereotype.Service;

/**
 * 接口调用日志 Service 实现。
 *
 * @author jiancai.zhong
 */
@Service
public class SysApiLogServiceImpl extends ServiceImpl<SysApiLogMapper, SysApiLog> implements SysApiLogService {
}
