package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.entity.SysErrorLog;
import com.zjc.demo.system.mapper.SysErrorLogMapper;
import com.zjc.demo.system.service.SysErrorLogService;
import org.springframework.stereotype.Service;

/**
 * 报错日志 Service 实现。
 *
 * @author jiancai.zhong
 */
@Service
public class SysErrorLogServiceImpl extends ServiceImpl<SysErrorLogMapper, SysErrorLog> implements SysErrorLogService {
}
