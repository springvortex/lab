package com.zjc.demo.core.aop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.zjc.demo.system.entity.SysUser;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link WebLogAspect} 出入参格式化与 jsonb 安全化的纯单元测试：
 * 落库文本必须恒为合法 JSON（占位符带引号、超长改写为截断标记对象），这是
 * sys_api_log / sys_error_log 的 jsonb 列能整行插入的前提。
 *
 * @author jiancai.zhong
 */
@DisplayName("WebLogAspect 出入参格式化与 jsonb 安全化")
class WebLogAspectJsonTest {

    private WebLogAspect aspect;

    private JsonMapper jsonMapper;

    @BeforeEach
    void setUp() throws Exception {
        aspect = new WebLogAspect();
        jsonMapper = JsonMapper.builder().build();
        Field field = WebLogAspect.class.getDeclaredField("jsonMapper");
        field.setAccessible(true);
        field.set(aspect, jsonMapper);
    }

    @Test
    @DisplayName("formatArgs 混入 web 对象仍产出合法 JSON，占位为类名字符串")
    void formatArgsWithWebObjectsStaysLegal() throws Exception {
        SysUser user = new SysUser();
        user.setUsername("zjc");
        HttpServletRequest request = new MockHttpServletRequest();
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(user, "user");

        String json = aspect.formatArgs(new Object[]{user, request, null, binding});

        // 整体必须是可解析的合法 JSON——历史上占位符是裸类名，PG 会整行拒绝
        assertThatCode(() -> jsonMapper.readTree(json)).doesNotThrowAnyException();
        assertThat(json)
                .contains("\"MockHttpServletRequest\"")
                .contains("\"BeanPropertyBindingResult\"")
                .contains("\"zjc\"");
    }

    @Test
    @DisplayName("toLoggable：常规对象转结构化节点，web 对象占位类名，null 透传")
    void toLoggableMapping() {
        SysUser user = new SysUser();
        user.setUsername("tom");

        Object mapped = aspect.toLoggable(user);
        assertThat(jsonMapper.writeValueAsString(mapped)).contains("\"tom\"");

        assertThat(aspect.toLoggable(new MockHttpServletRequest()))
                .isEqualTo("MockHttpServletRequest");
        assertThat(aspect.toLoggable(null)).isNull();
    }

    @Test
    @DisplayName("jsonbSafe：长度内原样返回，超长改写为合法的截断标记对象")
    void jsonbSafeRewritesOversizedJson() throws Exception {
        String normal = "{\"username\":\"zjc\"}";
        assertThat(aspect.jsonbSafe(normal)).isSameAs(normal);

        StringBuilder oversized = new StringBuilder("[");
        for (int i = 0; i < 600; i++) {
            oversized.append("{\"pad\":\"").append("x".repeat(20)).append("\"},");
        }
        oversized.setLength(oversized.length() - 1);
        oversized.append("]");

        String rewritten = aspect.jsonbSafe(oversized.toString());
        assertThat(rewritten).isNotNull().isNotSameAs(oversized.toString());
        // 改写产物仍必须是合法 JSON，且携带截断标记与原文长度
        var node = jsonMapper.readTree(rewritten);
        assertThat(node.get("truncated").isBoolean()).isTrue();
        assertThat(node.get("truncated").asBoolean()).isTrue();
        assertThat(node.get("length").asLong()).isEqualTo(oversized.length());
        assertThat(node.get("preview").asString()).startsWith("[");
    }

    @Test
    @DisplayName("null 透传 jsonbSafe")
    void jsonbSafePassesNullThrough() {
        assertThat(aspect.jsonbSafe(null)).isNull();
    }
}
