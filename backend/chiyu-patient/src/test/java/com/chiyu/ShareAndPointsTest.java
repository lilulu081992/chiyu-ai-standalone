package com.chiyu;

import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.PointsTxn;
import com.chiyu.points.PointsService;
import com.chiyu.points.PointsTxnType;
import com.chiyu.repository.PointsTxnMapper;
import com.chiyu.share.ShareService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * v21 分享得积分 + 门店积分明细回归。
 * <p>
 * 覆盖：短链复用与小程序码 scene、短链落地页、好友首次进入给推荐人发积分、
 * 防自邀 / 防重复 / 不同好友可再次奖励，以及积分明细按增加减少两个方向展示。
 */
@SpringBootTest(properties = {"chiyu.miniapp.mock-login=true", "chiyu.auth.dev-header-fallback=false"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class ShareAndPointsTest {

    private static final long STORE_ID = 1001L;

    @Autowired private MockMvc mvc;
    @Autowired private ShareService shareService;
    @Autowired private PointsService pointsService;
    @Autowired private PointsTxnMapper txnMapper;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TenantContext.set(STORE_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("同一患者同一门店复用短链，返回短链、scene 与奖励积分；短码可公开解析")
    void shareLinkIsStableAndResolvable() throws Exception {
        String token = login("v21-referrer-link");
        JsonNode first = getJson("/api/v1/public/patient/share/my?storeId=" + STORE_ID, token, 200).path("data");
        JsonNode second = getJson("/api/v1/public/patient/share/my?storeId=" + STORE_ID, token, 200).path("data");

        String code = first.path("code").asText();
        assertThat(code).matches("[A-Z0-9]{4,16}");
        assertThat(second.path("code").asText()).isEqualTo(code);
        assertThat(first.path("shortUrl").asText()).endsWith("/s/" + code);
        assertThat(first.path("scene").asText()).isEqualTo("r=" + code);
        assertThat(first.path("rewardPoints").asInt()).isGreaterThan(0);
        assertThat(first.path("storeName").asText()).isNotBlank();
        // 本地未配微信凭证时码图为空但短链仍可用，接口本身必须成功返回

        JsonNode resolved = getJson("/api/v1/public/patient/share/" + code, null, 200).path("data");
        assertThat(resolved.path("code").asText()).isEqualTo(code);
        assertThat(resolved.path("storeId").asLong()).isEqualTo(STORE_ID);
    }

    @Test
    @DisplayName("短链落地页可直接打开，且只依赖同域公开解析接口")
    void landingPageRenders() throws Exception {
        String token = login("v21-referrer-landing");
        String code = myLink(token).path("code").asText();

        MvcResult result = mvc.perform(get("/s/" + code)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("到店有礼");
        assertThat(html).contains("/api/v1/public/patient/share/" + code);

        // 非法短码走友好错误页，不会 500
        MvcResult bad = mvc.perform(get("/s/!!!")).andReturn();
        assertThat(bad.getResponse().getStatus()).isEqualTo(200);
        assertThat(bad.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("链接无效");
    }

    @Test
    @DisplayName("好友首次进入给推荐人发积分，重复进入与自邀不再发放")
    void inviteRewardsReferrerOnce() throws Exception {
        JsonNode referrerLogin = postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "v21-referrer"), null, 200).path("data");
        String referrerToken = referrerLogin.path("token").asText();
        long referrerId = referrerLogin.path("patient").path("id").asLong();
        JsonNode link = myLink(referrerToken);
        String code = link.path("code").asText();
        int reward = link.path("rewardPoints").asInt();

        // 好友 A 首次登录带短码
        postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "v21-invitee-a", "ref", code), null, 200);
        assertThat(storeBalance(referrerToken)).isEqualTo(reward);

        JsonNode txns = getJson("/api/v1/public/patient/points/txns?storeId=" + STORE_ID,
                referrerToken, 200).path("data");
        assertThat(txns.size()).isEqualTo(1);
        assertThat(txns.get(0).path("type").asText()).isEqualTo("SHARE");
        assertThat(txns.get(0).path("typeLabel").asText()).isEqualTo("分享奖励");
        assertThat(txns.get(0).path("direction").asText()).isEqualTo("IN");
        assertThat(txns.get(0).path("signedAmount").asInt()).isEqualTo(reward);
        assertThat(txns.get(0).path("balanceAfter").asInt()).isEqualTo(reward);

        // 老用户再次用同一短码登录：只刷新登录态，不再奖励
        postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "v21-invitee-a", "ref", code), null, 200);
        assertThat(storeBalance(referrerToken)).isEqualTo(reward);

        // 自己扫自己的码：服务层直接拦截
        shareService.rewardOnInvite(code, referrerId);
        assertThat(storeBalance(referrerToken)).isEqualTo(reward);

        // 另一位新好友仍可触发奖励
        postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "v21-invitee-b", "ref", code), null, 200);
        assertThat(storeBalance(referrerToken)).isEqualTo(reward * 2);
    }

    @Test
    @DisplayName("积分明细只按增加/减少两个方向展示，未知类型按增加兜底")
    void pointsTxnsShowInAndOut() throws Exception {
        JsonNode login = postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "v21-txn-view"), null, 200).path("data");
        String token = login.path("token").asText();
        long patientId = login.path("patient").path("id").asLong();

        pointsService.grant(STORE_ID, patientId, 30, PointsTxnType.GRANT,
                "test", "V21-GRANT-1", "门店赠送");
        pointsService.grant(STORE_ID, patientId, 20, PointsTxnType.CAMPAIGN,
                "test", "V21-CAMPAIGN-1", "活动奖励");
        pointsService.grant(STORE_ID, patientId, 10, PointsTxnType.SHARE,
                "test", "V21-SHARE-1", "分享奖励");
        // 扣减方向：手工落一条 DEDUCT 流水，验证明细视图的符号与文案映射
        PointsTxn out = new PointsTxn();
        out.setTenantId(STORE_ID);
        out.setPatientId(patientId);
        out.setType("DEDUCT");
        out.setAmount(5);
        out.setBalanceAfter(55);
        out.setOperator("test");
        out.setIdempotencyKey("V21-DEDUCT-1");
        out.setRemark("手工扣减");
        out.setCreatedAt(LocalDateTime.now());
        txnMapper.insert(out);

        JsonNode all = getJson("/api/v1/public/patient/points/txns", token, 200).path("data");
        assertThat(all.size()).isEqualTo(4);
        long income = 0;
        long outgoing = 0;
        for (JsonNode txn : all) {
            if ("IN".equals(txn.path("direction").asText())) {
                income++;
                assertThat(txn.path("signedAmount").asInt()).isPositive();
                assertThat(txn.path("typeLabel").asText()).isNotBlank();
            } else {
                outgoing++;
                assertThat(txn.path("direction").asText()).isEqualTo("OUT");
                assertThat(txn.path("signedAmount").asInt()).isNegative();
                assertThat(txn.path("typeLabel").asText()).isEqualTo("扣减");
            }
        }
        assertThat(income).isEqualTo(3);
        assertThat(outgoing).isEqualTo(1);

        JsonNode filtered = getJson("/api/v1/public/patient/points/txns?storeId=" + STORE_ID,
                token, 200).path("data");
        assertThat(filtered.size()).isEqualTo(4);
        assertThat(filtered.get(0).path("storeName").asText()).isNotBlank();
    }

    @Test
    @DisplayName("未登录不能查看我的短链与积分明细")
    void authIsRequired() throws Exception {
        JsonNode link = getRaw("/api/v1/public/patient/share/my?storeId=" + STORE_ID, null);
        assertThat(link.path("code").asInt()).isNotEqualTo(0);
        JsonNode txns = getRaw("/api/v1/public/patient/points/txns", null);
        assertThat(txns.path("code").asInt()).isNotEqualTo(0);
    }

    // ==================== 工具 ====================

    private JsonNode myLink(String token) throws Exception {
        return getJson("/api/v1/public/patient/share/my?storeId=" + STORE_ID, token, 200).path("data");
    }

    private int storeBalance(String token) throws Exception {
        JsonNode list = getJson("/api/v1/public/patient/points", token, 200).path("data");
        for (JsonNode item : list) {
            if (item.path("storeId").asLong() == STORE_ID) {
                return item.path("balance").asInt();
            }
        }
        return 0;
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
        MvcResult result = mvc.perform(rawGet(url, token)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode getRaw(String url, String token) throws Exception {
        MvcResult result = mvc.perform(rawGet(url, token)).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private MockHttpServletRequestBuilder rawGet(String url, String token) {
        MockHttpServletRequestBuilder builder = get(url);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }
}
