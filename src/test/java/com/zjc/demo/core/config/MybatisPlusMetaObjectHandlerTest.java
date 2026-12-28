package com.zjc.demo.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zjc.demo.system.entity.SysUser;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * {@link MybatisPlusMetaObjectHandler} 操作人填充的上下文语义守卫。
 *
 * <p>
 * 两条行为：非 Web 线程（异步落库 / 定时任务）快速短路返回 null，不走 Sa-Token
 * 的上下文异常路径（高频写入的热路径优化）；有 Spring 请求上下文但无 Sa-Token
 * 会话（未登录）时异常被兜住，同样安静返回 null——填充行为永远不炸写入。
 *
 * @author jiancai.zhong
 */
@DisplayName("MetaObjectHandler 操作人填充的上下文语义")
class MybatisPlusMetaObjectHandlerTest {

    private final MybatisPlusMetaObjectHandler handler = new MybatisPlusMetaObjectHandler();

    /**
     * strictInsertFill 依赖 MP 的 TableInfo 元数据：纯单测没有 MyBatis 启动流程，
     * 手工为 SysUser 注册元数据，否则 strictFill 直接 NPE。
     */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), SysUser.class);
    }

    @AfterEach
    void cleanContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * 非 Web 线程（无请求上下文）：时间字段照填，操作人留空且不抛异常。
     */
    @Test
    @DisplayName("无请求上下文：时间填充、操作人留空、不抛异常")
    void noRequestContextFillsTimeOnly() {
        SysUser user = new SysUser();

        assertThatCode(() -> handler.insertFill(SystemMetaObject.forObject(user))).doesNotThrowAnyException();
        assertThat(user.getCreateTime()).isNotNull();
        assertThat(user.getUpdateTime()).isNotNull();
        assertThat(user.getCreateBy()).isNull();
        assertThat(user.getUpdateBy()).isNull();
    }

    /**
     * 有 Spring 请求上下文但无 Sa-Token 会话（未登录请求）：Sa-Token 的上下文异常
     * 被 currentUserId 兜住，操作人留空、写入不被打断。
     */
    @Test
    @DisplayName("有请求上下文但未登录：异常兜底、操作人留空、不抛异常")
    void requestContextWithoutLoginSwallowsSaTokenException() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
        SysUser user = new SysUser();

        assertThatCode(() -> handler.insertFill(SystemMetaObject.forObject(user))).doesNotThrowAnyException();
        assertThat(user.getCreateBy()).isNull();
        assertThat(user.getCreateTime()).isNotNull();
    }

    /**
     * 更新填充同样安静：无请求上下文时只刷新时间，操作人不动。
     */
    @Test
    @DisplayName("无请求上下文的 update：时间刷新、操作人不动、不抛异常")
    void updateFillWithoutContextRefreshesTimeOnly() {
        SysUser user = new SysUser();
        user.setUpdateBy(42L);

        assertThatCode(() -> handler.updateFill(SystemMetaObject.forObject(user))).doesNotThrowAnyException();
        assertThat(user.getUpdateTime()).isNotNull();
        // 操作人语义只属于 Web 请求线程：无上下文时连已有值都不动（由调用侧决定语义）
        assertThat(user.getUpdateBy()).isEqualTo(42L);
    }
}
