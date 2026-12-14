package com.chiyu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 患者端营销活动链路：活动详情、领奖、防重复领取与领取记录。
 */
@SpringBootTest(properties = {"chiyu.miniapp.mock-login=true", "chiyu.auth.dev-header-fallback=false"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class MarketingCampaignTest {

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("活动详情返回奖励信息与未领取状态")
    void campaignDetail() throws Exception {
        String token = login("marketing-detail");
        JsonNode data = getJson("/api/v1/public/patient/campaigns/6001", token, 200).path("data");

        assertThat(data.path("title").asText()).isEqualTo("新客到店礼");
        assertThat(data.path("rewardType").asText()).isEqualTo("COUPON");
        assertThat(data.path("rewardValue").asInt()).isEqualTo(50);
        assertThat(data.path("rewardUnit").asText()).isEqualTo("元");
        assertThat(data.path("claimed").asBoolean()).isFalse();
        assertThat(data.path("storeName").asText()).isNotBlank();
    }

    @Test
    @DisplayName("到店入口返回门店当前进行中的活动")
    void activeCampaign() throws Exception {
        String token = login("marketing-active");
        JsonNode data = getJson("/api/v1/public/patient/campaigns/active?storeId=1001", token, 200)
                .path("data");

        assertThat(data.path("id").asLong()).isEqualTo(6001L);
        assertThat(data.path("title").asText()).isEqualTo("新客到店礼");
    }

    @Test
    @DisplayName("小程序首页可拿到全部门店活动，代金券与积分都在列表中")
    void activeCampaignList() throws Exception {
        String token = login("marketing-list");
        JsonNode data = getJson("/api/v1/public/patient/campaigns?storeId=1001", token, 200)
                .path("data");

        assertThat(data.size()).isGreaterThanOrEqualTo(2);
        assertThat(data.toString()).contains("代金券");
        assertThat(data.toString()).contains("积分");
    }

    @Test
    @DisplayName("填写资料领取代金券，并能在我的福利中看到记录")
    void claimAndListRecords() throws Exception {
        String token = login("marketing-claim");
        JsonNode claim = claim(token, "13812345678", 200).path("data");

        assertThat(claim.path("rewardType").asText()).isEqualTo("COUPON");
        assertThat(claim.path("rewardCode").asText()).startsWith("CY");
        assertThat(claim.path("status").asText()).isEqualTo("GRANTED");
        assertThat(claim.path("source").asText()).isEqualTo("SHARE");

        JsonNode records = getJson("/api/v1/public/patient/campaigns/claims", token, 200).path("data");
        assertThat(records.size()).isEqualTo(1);
        assertThat(records.get(0).path("campaignTitle").asText()).isEqualTo("新客到店礼");
        assertThat(records.get(0).path("rewardCode").asText()).isEqualTo(claim.path("rewardCode").asText());

        JsonNode detail = getJson("/api/v1/public/patient/campaigns/6001", token, 200).path("data");
        assertThat(detail.path("claimed").asBoolean()).isTrue();
        assertThat(detail.path("claim").path("rewardCode").asText())
                .isEqualTo(claim.path("rewardCode").asText());
    }

    @Test
    @DisplayName("同一患者同一活动重复领取被拒绝")
    void duplicateClaimRejected() throws Exception {
        String token = login("marketing-duplicate");
        claim(token, "13812345678", 200);

        JsonNode second = claim(token, "13812345678", 400);
        assertThat(second.path("code").asInt()).isEqualTo(40901);
        assertThat(second.path("message").asText()).contains("已领取");
    }

    @Test
    @DisplayName("手机号格式不正确时拒绝领取")
    void invalidPhoneRejected() throws Exception {
        String token = login("marketing-phone");
        JsonNode result = claim(token, "12345", 400);
        assertThat(result.path("message").asText()).contains("手机号");
    }

    // ==================== 工具 ====================

    private JsonNode claim(String token, String phone, int expectStatus) throws Exception {
        return postJson("/api/v1/public/patient/campaigns/6001/claim",
                Map.of("name", "测试患者", "phone", phone, "source", "SHARE", "referrer", "1"),
                token, expectStatus);
    }

    private String login(String code) throws Exception {
        return postJson("/api/v1/public/patient/auth/login", Map.of("code", code), null, 200)
                .path("data").path("token").asText();
    }

    private JsonNode postJson(String url, Map<String, Object> payload, String token, int expectStatus)
            throws Exception {
        MockHttpServletRequestBuilder builder = post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(payload));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode getJson(String url, String token, int expectStatus) throws Exception {
        MockHttpServletRequestBuilder builder = get(url);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
