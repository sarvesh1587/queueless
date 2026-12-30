package com.queueless.notification.application;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Against a real HTTP server that answers as each test wants. */
class HttpSmsSenderTest {

    private final AtomicInteger requests = new AtomicInteger();
    private volatile int answer;
    private HttpServer provider;
    private HttpSmsSender sender;

    @BeforeEach
    void start() throws Exception {
        provider = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        provider.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
        });
        provider.start();
        SmsProperties properties = new SmsProperties(SmsProperties.Mode.HTTP, Path.of("unused"),
                URI.create("http://localhost:" + provider.getAddress().getPort() + "/"), "user", "secret", "QUEUE");
        sender = new HttpSmsSender(properties, new ProviderBreakers(new SimpleMeterRegistry()));
    }

    @AfterEach
    void stop() {
        provider.stop(0);
    }

    @Test
    void stopsCallingAProviderThatIsDown() {
        answer = 503;
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(this::send).isInstanceOf(HttpServerErrorException.class);
        }
        assertThatThrownBy(this::send).isInstanceOf(CallNotPermittedException.class);
        assertThat(requests).hasValue(5);
    }

    @Test
    void oneRefusedNumberAfterAnotherIsNoOutage() {
        answer = 400;
        for (int i = 0; i < 12; i++) {
            assertThatThrownBy(this::send).isInstanceOf(HttpClientErrorException.class);
        }
        assertThat(requests).hasValue(12);
    }

    private void send() {
        sender.send("+919812345678", "Hello");
    }
}
