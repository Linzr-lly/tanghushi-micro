package com.tangnurse.ai.qa.retriever;

import com.sun.net.httpserver.HttpServer;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证 qa→knowledge 的 HTTP 调用与失败降级，不依赖真实 ES/外部服务。 */
class RemoteKnowledgeRetrieverTest {

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void mapsRemoteResponseToChunks() throws Exception {
        AtomicReference<String> receivedBody = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/retrieve", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = ("[{\"chunkId\":1001001,\"docId\":1001,\"chunkNo\":1,"
                    + "\"chapter\":\"第二章 饮食治疗\",\"contentType\":3,\"content\":\"粥与血糖\","
                    + "\"semanticScore\":0.9,\"rerankScore\":null}]").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();

        KnowledgeRetriever retriever = new RemoteKnowledgeRetriever(
                "http://127.0.0.1:" + server.getAddress().getPort(), (q, r, k) -> List.of());
        List<RetrievedChunk> chunks = retriever.retrieve("早上血糖高能吃粥吗", "血糖 粥", List.of("血糖"));

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).chunkId()).isEqualTo(1001001L);
        assertThat(chunks.get(0).semanticScore()).isEqualTo(0.9);
        assertThat(receivedBody.get()).contains("originalQuestion").contains("rewrittenQuestion").contains("keywords");
    }

    @Test
    void fallsBackWhenRemoteUnavailable() {
        KnowledgeRetriever fallback = (q, r, k) -> List.of(RetrievedChunk.of(999L, 9L, "降级片段", 0.1));
        KnowledgeRetriever retriever = new RemoteKnowledgeRetriever("http://127.0.0.1:1", fallback);

        List<RetrievedChunk> chunks = retriever.retrieve("任意问题", "", List.of());

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).chunkId()).isEqualTo(999L);
    }
}
