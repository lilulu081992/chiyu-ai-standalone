package com.chiyu.media;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 音频接入端点注册。
 * <p>
 * 路径固定为 {@code /ws/media}，门店与主叫通过查询参数传入：
 * {@code ws://host/ws/media?tenantId=1001&token=xxx&caller=138xxxx}。
 * <p>
 * 握手不经过 {@code AuthInterceptor}（那是 MVC 拦截器），所以身份校验在
 * {@link MediaWebSocketHandler} 内自行完成，靠共享密钥而不是 JWT——
 * 语音网关拿不到用户登录态。
 */
@Configuration
@EnableWebSocket
public class MediaWebSocketConfig implements WebSocketConfigurer {

    private final MediaWebSocketHandler handler;

    public MediaWebSocketConfig(MediaWebSocketHandler handler) {
        this.handler = handler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/media")
                .setAllowedOriginPatterns("*");
    }
}
