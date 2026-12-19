package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.embedding.HashingEmbeddingClient;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rerank.NoopRerankClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ES BM25 + kNN 混合检索、RRF 融合、向量路降级 */
class EsVectorRetrieverTest {

    private static final String QUESTION = "早上血糖高能吃粥吗";
    private static final String CONTENT = "早上血糖高能吃粥吗？建议选择低 GI 主食并控制粥的摄入量。";

    private MockEsServer es;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        es = new MockEsServer();
    }

    @AfterEach
    void tearDown() {
        es.close();
    }

    @Test
    void hybridRetrievalIssuesBothQueriesAndFusesWithRrf() throws Exception {
        es.setSearchResponder(body -> body.contains("\"knn\"")
                ? hits(hit(2002002L, 2002L, CONTENT, 0.90), hit(1001001L, 1001L, CONTENT, 0.75))
                : hits(hit(1001001L, 1001L, CONTENT, 4.0), hit(3003003L, 3003L, CONTENT, 2.0)));

        List<RetrievedChunk> result = retriever(new HashingEmbeddingClient(1024))
                .retrieve(QUESTION, null, List.of());

        List<MockEsServer.Request> searches = es.requests().stream()
                .filter(r -> r.path().endsWith("/_search")).toList();
        assertEquals(2, searches.size());
        String keywordBody = searches.stream().filter(r -> !r.body().contains("\"knn\""))
                .findFirst().orElseThrow().body();
        String knnBody = searches.stream().filter(r -> r.body().contains("\"knn\""))
                .findFirst().orElseThrow().body();
        assertTrue(keywordBody.contains("\"match\""));
        JsonNode knn = mapper.readTree(knnBody).path("knn");
        assertEquals("emb", knn.path("field").asText());
        assertEquals(1024, knn.path("query_vector").size());
        assertEquals(20, knn.path("k").asInt());
        assertEquals(100, knn.path("num_candidates").asInt());

        // 1001 同时命中两路，RRF 分最高；2002 仅向量路，3003 仅关键词路
        assertEquals(3, result.size());
        assertEquals(List.of(1001001L, 2002002L, 3003003L),
                result.stream().map(RetrievedChunk::chunkId).toList());
        assertEquals(1001L, result.get(0).docId());
        assertTrue(result.get(0).semanticScore() > result.get(2).semanticScore());
        assertTrue(result.stream().allMatch(c -> c.semanticScore() >= 0 && c.semanticScore() <= 1));
    }

    @Test
    void vectorFailureFallsBackToKeywordOnly() {
        es.setSearchResponder(body -> {
            if (body.contains("\"knn\"")) {
                throw new IllegalStateException("kNN 不可用");
            }
            return hits(hit(1001001L, 1001L, CONTENT, 4.0));
        });
        List<RetrievedChunk> result = retriever(new HashingEmbeddingClient(1024))
                .retrieve(QUESTION, null, List.of());
        assertEquals(1, result.size());
        assertEquals(1001001L, result.get(0).chunkId());
        assertEquals(1.0, result.get(0).semanticScore(), 1e-6);
    }

    @Test
    void embeddingFailureStillAllowsKeywordRetrieval() {
        es.setSearchResponder(body -> body.contains("\"knn\"")
                ? hits(hit(2002002L, 2002L, CONTENT, 0.90))
                : hits(hit(1001001L, 1001L, CONTENT, 4.0)));
        List<RetrievedChunk> result = retriever(text -> {
            throw new IllegalStateException("embedding 服务不可用");
        }).retrieve(QUESTION, null, List.of());
        assertEquals(1, result.size());
        assertEquals(1001001L, result.get(0).chunkId());
        assertEquals(1, es.requests().stream().filter(r -> r.path().endsWith("/_search")).count());
    }

    @Test
    void noEmbeddingClientSkipsKnnQuery() {
        es.setSearchResponder(body -> hits(hit(1001001L, 1001L, CONTENT, 4.0)));
        List<RetrievedChunk> result = retriever(null).retrieve(QUESTION, null, List.of());
        assertEquals(1, result.size());
        List<MockEsServer.Request> searches = es.requests().stream()
                .filter(r -> r.path().endsWith("/_search")).toList();
        assertEquals(1, searches.size());
        assertFalse(searches.get(0).body().contains("\"knn\""));
    }

    @Test
    void allFailuresReturnEmptyInsteadOfThrowing() {
        es.setSearchStatus(500);
        assertTrue(retriever(new HashingEmbeddingClient(1024))
                .retrieve(QUESTION, null, List.of()).isEmpty());
    }

    @Test
    void lowScoreChunksAreFilteredOut() {
        es.setSearchResponder(body -> body.contains("\"knn\"")
                ? MockEsServer.EMPTY_HITS
                : hits(hit(1001001L, 1001L, CONTENT, 8.0), hit(3003003L, 3003L, CONTENT, 1.0)));
        List<RetrievedChunk> result = retriever(null).retrieve(QUESTION, null, List.of());
        // top=1.0，floor=0.55，归一化 0.125 的片段被剔除
        assertEquals(1, result.size());
        assertEquals(1001001L, result.get(0).chunkId());
    }

    private EsKnowledgeRetriever retriever(com.tangnurse.ai.qa.embedding.EmbeddingClient embedding) {
        EsRestClient client = new EsRestClient(es.url(), "slow_disease_kb", "", "", 3000L);
        return new EsKnowledgeRetriever(client, embedding, new NoopRerankClient(),
                8, 60, 20, 100, 3, 0.50, 0.25, 0.55);
    }

    private static String hits(String... items) {
        return "{\"hits\":{\"hits\":[" + String.join(",", items) + "]}}";
    }

    private static String hit(long chunkId, long docId, String content, double score) {
        return "{\"_id\":\"" + chunkId + "\",\"_score\":" + score + ",\"_source\":{"
                + "\"chunk_id\":" + chunkId + ",\"doc_id\":" + docId
                + ",\"chunk_no\":1,\"chapter\":\"第二章 饮食治疗\",\"content_type\":3"
                + ",\"content\":\"" + content + "\"}}";
    }
}
