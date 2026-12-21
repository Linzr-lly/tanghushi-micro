package com.tangnurse.probe;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证 OpenFeign 5.0.4 在 Boot 4.1.3 / Jackson 3 基线下能正常解码 JSON。
 * 用 JDK 内置 HttpServer 做桩，不依赖外部服务。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class FeignJacksonProbeTest {

    private static final HttpServer SERVER;
    private static final int PORT;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            SERVER.createContext("/ping", exchange -> {
                byte[] body = "{\"status\":\"pong\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            SERVER.start();
            PORT = SERVER.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException("无法启动 Feign 测试桩", e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("probe.server.port", () -> PORT);
    }

    @Autowired
    private ProbeClient probeClient;

    @Test
    void feignShouldDecodeJsonWithJackson3Baseline() {
        ProbeClient.PingResponse response = probeClient.ping();
        assertEquals("pong", response.status());
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }
}
