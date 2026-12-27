package com.zjc.demo.system.audit;

import com.zjc.demo.core.audit.AuditSnapshotProvider;
import com.zjc.demo.system.entity.SysRole;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.SysRoleService;
import com.zjc.demo.system.service.SysUserService;
import jakarta.annotation.Resource;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 审计快照提供方实现：按对象类型路由到对应的业务 Service 查询，
 * 实体经 JsonMapper 转属性 Map 交由切面统一脱敏与 diff。
 *
 * <p>
 * 当前支持 SysUser / SysRole；新增可审计对象时在这里登记一个 case 即可。
 * 逻辑删除后的记录查询返回 {@code null}——恰好表达 DELETE 场景的 after 缺失。
 * password 等敏感键的剔除与手机号打码在切面统一做（脱敏口径只有一处），
 * 本实现返回原始字段。
 *
 * @author jiancai.zhong
 */
@Component
public class SysAuditSnapshotProvider implements AuditSnapshotProvider {

    private static final Set<String> SUPPORTED_TYPES = Set.of("SysUser", "SysRole");

    /**
     * Boot 自动配置的 JsonMapper：LocalDateTime 按全局日期格式序列化。
     */
    @Resource
    private JsonMapper jsonMapper;

    @Resource
    private SysUserService sysUserService;

    @Resource
    private SysRoleService sysRoleService;

    @Override
    public Set<String> supportedObjectTypes() {
        return SUPPORTED_TYPES;
    }

    @Override
    public Map<String, Object> loadSnapshot(String objectType, Long objectId) {
        Object entity = switch (objectType) {
            case "SysUser" -> sysUserService.getById(objectId);
            case "SysRole" -> sysRoleService.getById(objectId);
            default -> null;
        };
        return entity != null ? toMap(entity) : null;
    }

    /**
     * 实体转属性 Map：先序列化成 JSON 再读回 Map，复用全局日期/命名配置。
     *
     * @param entity 业务实体
     * @return 属性名 → 值
     */
    private Map<String, Object> toMap(Object entity) {
        return jsonMapper.readValue(jsonMapper.writeValueAsString(entity),
                new TypeReference<Map<String, Object>>() {
                });
    }
}
