package com.queueless.realtime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * STOMP over WebSocket at /api/ws. The handshake is accepted only from the address people open, which stops other
 * sites from using a visitor's cookie. What each connection may listen to is decided in {@link SubscriptionGuard}.
 */
@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final SubscriptionGuard guard;
    private final String publicUrl;

    WebSocketConfig(SubscriptionGuard guard, @Value("${queueless.public-url}") String publicUrl) {
        this.guard = guard;
        this.publicUrl = publicUrl;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Named, because behind a proxy the port in the address bar is not the one this application sees.
        registry.addEndpoint("/api/ws").setAllowedOrigins(publicUrl.replaceFirst("(?<=[^:/])/.*$", "")).setHandshakeHandler(new SessionHandshakeHandler());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        ThreadPoolTaskScheduler heartbeats = new ThreadPoolTaskScheduler();
        heartbeats.setPoolSize(1);
        heartbeats.setThreadNamePrefix("ws-heartbeat-");
        heartbeats.setDaemon(true);
        heartbeats.initialize();
        registry.enableSimpleBroker("/topic", "/queue").setHeartbeatValue(new long[] {20_000, 20_000})
                .setTaskScheduler(heartbeats);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(guard);
    }

    /** Clients only subscribe, so their frames are tiny. */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setMessageSizeLimit(4 * 1024).setSendBufferSizeLimit(256 * 1024).setSendTimeLimit(10_000);
    }
}
