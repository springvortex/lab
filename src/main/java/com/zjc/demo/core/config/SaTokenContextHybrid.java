package com.zjc.demo.core.config;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.context.model.SaResponse;
import cn.dev33.satoken.context.model.SaStorage;
import cn.dev33.satoken.context.model.SaTokenContextModelBox;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;

/**
 * Spring MVC 与 ThreadLocal 的混合上下文：同时兼容 starter 过滤器链与切片测试两种运行形态。
 *
 * <p>
 * 背景：Sa-Token 1.46 starter 的 {@code SaTokenContextFilterForJakartaServlet} 在请求入口调
 * {@code SaManager.getSaTokenContext().setContext(...)} 写 ThreadLocal box，同链的
 * {@code SaTokenCorsFilterForJakartaServlet} 再调 {@code getModelBox()} 读取——若 SaManager 的
 * context 是 {@link SaTokenContextForSpringInJakartaServlet}（ReadOnly），这两步分别是空操作与
 * 恒 null，任何进 starter 过滤器链的请求都会在 CorsFilter 抛 NPE（生产与全上下文测试同炸，
 * 仅 {@code @WebMvcTest} 切片因不装配 starter 自动配置而侥幸通过）。
 *
 * <p>
 * 本实现的取舍：{@code setContext / clearContext / getModelBox} 委托 Sa-Token 的 ThreadLocal
 * 员工类（与 starter 过滤器链配套），ThreadLocal 无值时 {@code getModelBox()} 就地构造一个只读
 * box——后者覆盖切片测试（无过滤器链）与非 HTTP 调用场景；{@code getRequest / getResponse /
 * getStorage} 保持父类的 RequestContextHolder 直连，行为与既往完全一致。
 *
 * @author jiancai.zhong
 */
public class SaTokenContextHybrid extends SaTokenContextForSpringInJakartaServlet {

    /**
     * 写路径委托 ThreadLocal：starter 的上下文过滤器按此语义写入请求 box，链尾清理。
     *
     * @param request  Sa 请求模型
     * @param response Sa 响应模型
     * @param storage  Sa 存储模型
     */
    @Override
    public void setContext(SaRequest request, SaResponse response, SaStorage storage) {
        SaTokenContextForThreadLocalStaff.setModelBox(request, response, storage);
    }

    /**
     * 清理 ThreadLocal box，防止线程池复用串上下文。
     */
    @Override
    public void clearContext() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    /**
     * 读 box：ThreadLocal 有值（过滤器链已写入）直接用；无值（切片 / 非 HTTP）就地构造只读 box，
     * 保证任何调用方拿到的 box 永不为 null。
     *
     * @return 非 null 的上下文 box
     */
    @Override
    public SaTokenContextModelBox getModelBox() {
        SaTokenContextModelBox box = SaTokenContextForThreadLocalStaff.getModelBoxOrNull();
        return box != null ? box : new SaTokenContextModelBox(getRequest(), getResponse(), getStorage());
    }
}
