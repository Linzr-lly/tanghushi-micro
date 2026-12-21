package com.tangnurse.ai.qa.retriever;

import com.sun.net.httpserver.HttpServer;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 以 client-mode=feign 启动 qa 上下文，并用本地 HTTP 桩模拟 knowledge-service 契约。
 * 验证 Feign 端点、JSON 解码与双栈开关本身，不依赖真实 Nacos Server。
 */
@SpringBootTest(properties = {
        "tangnurse.ai.qa.knowledge.client-mode=feign",
        "spring.ai.dashscope.api-key=test-key",
        "tangnurse.ai.qa.rewrite.enabled=false",
        "tangnurse.ai.qa.answer.mode=extractive"
})
class FeignKnowledgeRetrieverIntegrationTest {

    private static final HttpServer SERVER;
    private static final int PORT;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            SERVER.createContext("/internal/v1/retrieve", exchange -> {
                byte[] body = ("[{\"chunkId\":1001001,\"docId\":1001,\"chunkNo\":1,"
                        + "\"chapter\":\"第二章 饮食治疗\",\"contentType\":3,\"content\":\"粥与血糖\","
                        + "\"semanticScore\":0.9,\"rerankScore\":null}]").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            SERVER.start();
            PORT = SERVER.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException("无法启动 knowledge 契约桩", e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.knowledge-service.url",
                () -> "http://127.0.0.1:" + PORT);
    }

    @Autowired
    private KnowledgeRetriever retriever;

    @Test
    void feignModeCallsRemoteContract() {
        List<RetrievedChunk> chunks = retriever.retrieve("早上血糖高能吃粥吗", "血糖 粥", List.of("血糖"));

        assertThat(retriever).isInstanceOf(RemoteKnowledgeRetriever.class);
        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).chunkId()).isEqualTo(1001001L);
        assertThat(chunks.get(0).content()).isEqualTo("粥与血糖");
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }
}
