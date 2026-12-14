package com.chiyu.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * 音频接入端到端验证。
 * <p>
 * 用 JDK 自带 WebSocket 客户端模拟语音网关：真实建连、真实建会话、真实走对话引擎。
 * 本地 profile 下语音实现是 mock（合成返回空音频），所以这里只断言文本链路，
 * 不假装验证了 ASR——那是需要云凭证的联调项。
 * <p>
 * 单独用一份内存库：这条用例会真实写入会话与用量，且运行在别的线程上无法回滚，
 * 混用主测试库会把日报与用量的精确断言带偏。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:media_gateway_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE")
@ActiveProfiles("local")
class MediaGatewayTest {

    @LocalServerPort
    private int port;

    private final ObjectMapper mapper = new ObjectMapper();
    private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final List<String> history = new CopyOnWriteArrayList<>();

    @Test
    @DisplayName("网关连接后收到开场白，发一句文本即可得到业务应答")
    void textTurnProducesBusinessReply() throws Exception {
        WebSocket socket = connect("/ws/media?tenantId=1001&caller=13800138000");
        try {
            JsonNode ready = await("ready");
            assertThat(ready.path("sessionId").asLong()).isPositive();
            assertThat(ready.path("reply").asText()).contains("齿语");

            socket.sendText("{\"type\":\"text\",\"text\":\"洗牙多少钱\"}", true).join();

            JsonNode reply = await("reply");
            assertThat(reply.path("text").asText()).isNotBlank();
            assertThat(reply.path("intent").asText()).isNotBlank();
        } finally {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
            socket.abort();
        }
    }

    @Test
    @DisplayName("缺少 tenantId 的连接被拒绝，不会建出无主会话")
    void missingTenantIsRejected() throws Exception {
        WebSocket socket = connect("/ws/media");
        try {
            JsonNode error = await("error");
            assertThat(error.path("message").asText()).contains("tenantId");
        } finally {
            socket.abort();
        }
    }

    // ------------------------------------------------------------------ 工具

    private WebSocket connect(String path) {
        try {
            return HttpClient.newHttpClient()
                    .newWebSocketBuilder()
                    .buildAsync(URI.create("ws://localhost:" + port + path), new Collector())
                    .get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("连接媒体端点失败", e);
        }
    }

    private JsonNode await(String type) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            String raw = messages.poll(500, TimeUnit.MILLISECONDS);
            if (raw == null) {
                continue;
            }
            JsonNode node = mapper.readTree(raw);
            if (type.equals(node.path("type").asText())) {
                return node;
            }
        }
        fail("未收到类型为 " + type + " 的消息，已收到：" + history);
        return null;
    }

    /** 把收到的文本帧按完整消息拼起来 */
    private final class Collector implements WebSocket.Listener {

        private final StringBuilder buffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String message = buffer.toString();
                buffer.setLength(0);
                history.add(message);
                messages.offer(message);
            }
            webSocket.request(1);
            return null;
        }
    }
}
