package com.chiyu.callcontrol;

import com.chiyu.repository.TenantMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP 呼叫转移实现验证，用本地假网关跑真实 HTTP。
 * <p>
 * 这组用例守的是"电话不能丢"的几个工程点：重试、幂等（409）、超时、未配置时明确失败。
 * 转移这类操作最忌讳的是"假装成功"——上层以为关了，患者却还打进来。
 */
@SpringBootTest
@ActiveProfiles("local")
class HttpCallControlTest {

    private static final Long TENANT_ID = 1001L;

    @Autowired
    private TenantMapper tenantMapper;

    private HttpServer server;
    private int port;
    private final List<String> receivedBodies = new CopyOnWriteArrayList<>();
    private final List<String> receivedSignatures = new CopyOnWriteArrayList<>();
    private final AtomicInteger callCount = new AtomicInteger();

    /** 每个用例可替换的响应策略 */
    private volatile Responder responder;

    interface Responder {
        void respond(HttpExchange exchange) throws IOException;
    }

    @BeforeEach
    void startGateway() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        responder = (exchange) -> reply(exchange, 200,
                "{\"code\":0,\"state\":\"ENABLED\",\"message\":\"ok\"}");
        server.createContext("/forwardings", exchange -> {
            callCount.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            receivedBodies.add(body);
            receivedSignatures.add(String.valueOf(exchange.getRequestHeaders().getFirst("X-Signature")));
            responder.respond(exchange);
        });
        server.start();
    }

    @AfterEach
    void stopGateway() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("开启转移：下发的指令包含门店号码、接入号与幂等号，且带签名")
    void enableSendsForwardingInstruction() {
        CallControlProvider.TransferResult result = provider().enableTransfer(
                TENANT_ID, "010-88880001", "400-100-0001");

        assertThat(result.success()).isTrue();
        assertThat(result.state()).isEqualTo(CallControlProvider.TransferState.ENABLED);
        assertThat(receivedBodies).hasSize(1);
        assertThat(receivedBodies.get(0))
                .contains("\"action\":\"ENABLE\"")
                .contains("010-88880001")
                .contains("400-100-0001")
                .contains("requestId");
        assertThat(receivedSignatures.get(0)).isNotBlank();
    }

    @Test
    @DisplayName("关闭转移：自动从数据库取门店公布号码，不依赖上层传参")
    void disableLooksUpPublicNumber() {
        responder = exchange -> reply(exchange, 200,
                "{\"code\":0,\"state\":\"DISABLED\",\"message\":\"off\"}");

        CallControlProvider.TransferResult result = provider().disableTransfer(TENANT_ID);

        assertThat(result.success()).isTrue();
        assertThat(result.state()).isEqualTo(CallControlProvider.TransferState.DISABLED);
        assertThat(receivedBodies.get(0))
                .contains("\"action\":\"DISABLE\"")
                .contains("010-88880001");
    }

    @Test
    @DisplayName("网关首次 500 会重试，第二次成功则整体判定成功")
    void retriesOnTransientFailure() {
        responder = exchange -> {
            if (callCount.get() == 1) {
                reply(exchange, 500, "boom");
            } else {
                reply(exchange, 200, "{\"code\":0,\"state\":\"ENABLED\"}");
            }
        };

        CallControlProvider.TransferResult result = provider().enableTransfer(
                TENANT_ID, "010-88880001", "400-100-0001");

        assertThat(result.success()).isTrue();
        assertThat(callCount.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("网关返回 409（重复请求）视为已生效，而不是失败")
    void duplicateRequestTreatedAsSuccess() {
        responder = exchange -> reply(exchange, 409, "duplicate");

        CallControlProvider.TransferResult result = provider().disableTransfer(TENANT_ID);

        assertThat(result.success()).isTrue();
        assertThat(result.state()).isEqualTo(CallControlProvider.TransferState.DISABLED);
        assertThat(result.message()).contains("已生效");
    }

    @Test
    @DisplayName("重试耗尽后明确失败并返回 UNKNOWN，绝不假装成功")
    void exhaustsRetriesAndReportsUnknown() {
        responder = exchange -> reply(exchange, 503, "unavailable");

        CallControlProvider.TransferResult result = provider().enableTransfer(
                TENANT_ID, "010-88880001", "400-100-0001");

        assertThat(result.success()).isFalse();
        assertThat(result.state()).isEqualTo(CallControlProvider.TransferState.UNKNOWN);
        assertThat(result.message()).contains("下发失败");
        assertThat(callCount.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("网关未配置时立即失败，提示检查配置而不是静默无动作")
    void unconfiguredFailsFast() {
        CallControlProperties props = props(port);
        props.setBaseUrl("");
        HttpCallControlProvider provider = new HttpCallControlProvider(props, tenantMapper);

        CallControlProvider.TransferResult result = provider.enableTransfer(
                TENANT_ID, "010-88880001", "400-100-0001");

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("网关未配置");
        assertThat(callCount.get()).isZero();
    }

    @Test
    @DisplayName("连接不通时把异常转成 UNKNOWN 而不是抛到业务流程里")
    void unreachableGatewayReportsUnknown() {
        CallControlProperties props = props(1); // 1 端口不会有服务
        HttpCallControlProvider provider = new HttpCallControlProvider(props, tenantMapper);

        CallControlProvider.TransferResult result = provider.enableTransfer(
                TENANT_ID, "010-88880001", "400-100-0001");

        assertThat(result.success()).isFalse();
        assertThat(result.state()).isEqualTo(CallControlProvider.TransferState.UNKNOWN);
    }

    @Test
    @DisplayName("查不到门店号码时关闭转移仍会尝试下发（保险丝优先）")
    void disableStillTriesWithoutNumber() {
        responder = exchange -> reply(exchange, 200, "{\"code\":0,\"state\":\"DISABLED\"}");

        CallControlProvider.TransferResult result = provider().disableTransfer(999999L);

        assertThat(result.success()).isTrue();
        assertThat(receivedBodies.get(0)).contains("\"publicNumber\":\"\"");
    }

    // ------------------------------------------------------------------ 工具

    private HttpCallControlProvider provider() {
        return new HttpCallControlProvider(props(port), tenantMapper);
    }

    private CallControlProperties props(int gatewayPort) {
        CallControlProperties props = new CallControlProperties();
        props.setProvider("http");
        props.setBaseUrl("http://127.0.0.1:" + gatewayPort);
        props.setAppId("chiyu-test");
        props.setAppSecret("test-secret-at-least-32-bytes-long-0001");
        props.setConnectTimeoutMs(1000);
        props.setReadTimeoutMs(2000);
        props.setMaxAttempts(2);
        return props;
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
