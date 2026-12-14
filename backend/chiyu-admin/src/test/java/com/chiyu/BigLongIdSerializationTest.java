package com.chiyu;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.chiyu.domain.KbArticle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 雪花 ID 序列化回归测试。
 * <p>
 * 守住"超大 Long 以字符串下发、小整数保持数字"这条边界，
 * 防止前端 JS 因 2^53 精度丢失而提交错误 ID。
 */
@SpringBootTest
@ActiveProfiles("local")
class BigLongIdSerializationTest {

    @Autowired
    private ObjectMapper mapper;

    @Test
    @DisplayName("容器 ObjectMapper 生效：雪花 ID 转字符串")
    void containerMapperSerializesBigLongAsString() throws Exception {
        long snowflake = 2_130_458_781_815_951_362L; // 19 位，超过 2^53
        String json = mapper.writeValueAsString(Map.of("id", snowflake, "tenantId", 1001L));
        assertThat(json).contains("\"id\":\"2130458781815951362\"");
        assertThat(json).contains("\"tenantId\":1001");
    }

    @Test
    @DisplayName("SafeLongSerializer 边界：2^53 以内保持数字")
    void safeLongStaysNumber() throws Exception {
        String json = mapper.writeValueAsString(Map.of("n", 9_007_199_254_740_992L, "big", 9_007_199_254_740_993L));
        assertThat(json).contains("\"n\":9007199254740992");
        assertThat(json).contains("\"big\":\"9007199254740993\"");
    }

    @Test
    @DisplayName("实体主键序列化为字符串")
    void entityIdSerializedAsString() throws Exception {
        KbArticle article = new KbArticle();
        article.setId(2_130_458_781_815_951_362L);
        article.setQuestion("测试");
        String json = mapper.writeValueAsString(article);
        assertThat(json).contains("\"id\":\"2130458781815951362\"");
    }
}
