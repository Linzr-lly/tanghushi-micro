package com.tangnurse.ai.qa.config;

import com.tangnurse.ai.qa.embedding.HashingEmbeddingClient;
import com.tangnurse.ai.qa.retriever.EsRestClient;
import com.tangnurse.ai.qa.retriever.MockEsServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 启动自检：建索引 + 向量化 bulk 灌库 + refresh */
class EsIndexInitializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void createsIndexAndBulkLoadsVectorizedChunks() throws Exception {
        try (MockEsServer es = new MockEsServer()) {
            QaRuntimeProperties runtime = new QaRuntimeProperties();
            runtime.getEs().setBootstrap(true);
            EsRestClient client = new EsRestClient(es.url(), "slow_disease_kb", "", "", 3000L);
            new EsIndexInitializer(client, new HashingEmbeddingClient(1024), runtime).run(null);

            List<MockEsServer.Request> requests = es.requests();
            MockEsServer.Request create = requests.stream()
                    .filter(r -> "PUT".equals(r.method())).findFirst().orElseThrow();
            JsonNode emb = mapper.readTree(create.body()).path("mappings").path("properties").path("emb");
            assertEquals("dense_vector", emb.path("type").asText());
            assertEquals(1024, emb.path("dims").asInt());
            assertEquals("cosine", emb.path("similarity").asText());

            MockEsServer.Request bulk = requests.stream()
                    .filter(r -> r.path().equals("/_bulk")).findFirst().orElseThrow();
            String[] lines = bulk.body().strip().split("\n");
            // knowledge_base.json 15 条，index 行 + 文档行交替
            assertEquals(30, lines.length);
            JsonNode action = mapper.readTree(lines[0]).path("index");
            assertEquals("slow_disease_kb", action.path("_index").asText());
            assertTrue(action.path("_id").asText().matches("\\d+"));
            JsonNode doc = mapper.readTree(lines[1]);
            assertTrue(doc.path("chunk_id").asLong() > 0);
            assertTrue(doc.path("doc_id").asLong() > 0);
            assertEquals(1024, doc.path("emb").size());
            assertTrue(doc.path("content").asText().length() > 0);

            assertTrue(requests.stream().anyMatch(r -> r.path().endsWith("/_refresh")));
        }
    }

    @Test
    void skipsBulkWhenIndexAlreadyHasDocuments() {
        try (MockEsServer es = new MockEsServer()) {
            es.setIndexExists(true);
            es.setCount(15);
            QaRuntimeProperties runtime = new QaRuntimeProperties();
            EsRestClient client = new EsRestClient(es.url(), "slow_disease_kb", "", "", 3000L);
            new EsIndexInitializer(client, new HashingEmbeddingClient(1024), runtime).run(null);
            assertTrue(es.requests().stream().noneMatch(r -> r.path().endsWith("/_bulk")
                    || "PUT".equals(r.method())));
        }
    }

    @Test
    void bootstrapFailureDoesNotThrow() {
        QaRuntimeProperties runtime = new QaRuntimeProperties();
        runtime.getEs().setUrl("http://127.0.0.1:1");
        EsRestClient client = new EsRestClient(runtime.getEs().getUrl(), "slow_disease_kb", "", "", 200L);
        new EsIndexInitializer(client, new HashingEmbeddingClient(1024), runtime).run(null);
    }
}
