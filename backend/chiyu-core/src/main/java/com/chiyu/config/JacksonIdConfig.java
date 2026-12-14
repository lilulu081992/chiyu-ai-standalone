package com.chiyu.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * 超大 Long（雪花 ID）以字符串下发，规避 JavaScript 精度丢失。
 * <p>
 * 实体主键与外键使用 MyBatis-Plus {@code ASSIGN_ID}（雪花算法），是 19 位 Long，
 * 超过 JS Number 安全上限 2^53。若以 JSON 数字下发，浏览器 {@code JSON.parse}
 * 会静默改写尾数（如 ...5951362 → ...5951400），导致编辑/删除/状态变更
 * 携带错误 ID，服务端报"不存在"并返回 400。
 * <p>
 * 序列化策略按值判断：只有绝对值超过 2^53 的 Long 才转字符串；tenantId、doctorId、
 * 计数等小整数保持数字不变，避免前端 {@code state.tenantId} 的严格比较与本地存储
 * 逻辑受影响。金额是 BigDecimal、计数是 Integer，均不受影响。
 * <p>
 * 后端 {@code @PathVariable Long}/{@code @RequestParam Long} 能把字符串路径参数
 * 自动转回 Long，请求侧无需改动。放在 core 模块，admin 与 patient 两个应用共享。
 */
@Configuration
public class JacksonIdConfig {

    /** JS Number 能精确表示的最大整数 2^53 */
    private static final long JS_SAFE_INTEGER = 9_007_199_254_740_992L;

    static class SafeLongSerializer extends StdSerializer<Long> {
        SafeLongSerializer() {
            super(Long.class);
        }

        @Override
        public void serialize(Long value, JsonGenerator gen, SerializerProvider provider) throws IOException {
            if (value != null && (value > JS_SAFE_INTEGER || value < -JS_SAFE_INTEGER)) {
                gen.writeString(value.toString());
            } else {
                gen.writeNumber(value);
            }
        }
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer longIdToString() {
        SafeLongSerializer serializer = new SafeLongSerializer();
        return builder -> {
            builder.serializerByType(Long.class, serializer);
            builder.serializerByType(Long.TYPE, serializer);
        };
    }
}
