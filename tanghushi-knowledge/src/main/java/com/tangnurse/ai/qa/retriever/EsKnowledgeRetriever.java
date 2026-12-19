package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.embedding.EmbeddingClient;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rerank.RerankClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Elasticsearch 慢病知识库混合检索（索引 slow_disease_kb）：
 * 路 A：title/content BM25 match 召回（归一化）；
 * 路 B：dense_vector(emb, cosine) kNN 召回，query_vector 由 EmbeddingClient 生成；
 * 两路按 RRF(k) 融合定序，再按 (关键词分, 向量余弦) 加权计算 semanticScore，
 * 低分片段过滤后交给 gte-rerank 精排。任一路失败自动降级为另一路，全失败返回空集合走兜底。
 */
public class EsKnowledgeRetriever implements KnowledgeRetriever {

    private static final Logger log = LoggerFactory.getLogger(EsKnowledgeRetriever.class);
    private static final List<String> SOURCE_FIELDS = List.of(
            "chunk_id", "doc_id", "chunk_no", "chapter", "content_type", "content");

    private final EsRestClient es;
    private final EmbeddingClient embeddingClient;
    private final RerankClient rerankClient;
    private final int topK;
    private final int rrfK;
    private final int knnK;
    private final int numCandidates;
    private final int candidateMultiplier;
    private final double vectorWeight;
    private final double minScore;
    private final double scoreFloorRatio;
    private final ObjectMapper mapper = new ObjectMapper();

    public EsKnowledgeRetriever(EsRestClient es, EmbeddingClient embeddingClient, RerankClient rerankClient,
                                int topK, int rrfK, int knnK, int numCandidates, int candidateMultiplier,
                                double vectorWeight, double minScore, double scoreFloorRatio) {
        this.es = es;
        this.embeddingClient = embeddingClient;
        this.rerankClient = rerankClient;
        this.topK = Math.max(1, topK);
        this.rrfK = Math.max(1, rrfK);
        this.knnK = Math.max(1, knnK);
        this.numCandidates = Math.max(this.knnK, numCandidates);
        this.candidateMultiplier = Math.max(1, candidateMultiplier);
        this.vectorWeight = Math.max(0.0, Math.min(1.0, vectorWeight));
        this.minScore = Math.max(0.0, minScore);
        this.scoreFloorRatio = Math.max(0.0, Math.min(1.0, scoreFloorRatio));
    }

    @Override
    public List<RetrievedChunk> retrieve(String original, String rewritten, List<String> keywords) {
        String query = (rewritten == null || rewritten.isBlank()) ? original : rewritten;
        if (query == null || query.isBlank()) {
            return List.of();
        }
        List<Scored> keywordHits = searchKeyword(query);
        List<Scored> vectorHits = searchVector(query);
        if (keywordHits.isEmpty() && vectorHits.isEmpty()) {
            return List.of();
        }

        List<RetrievedChunk> keywordRanked = keywordHits.stream().map(Scored::chunk).toList();
        List<RetrievedChunk> vectorRanked = vectorHits.stream().map(Scored::chunk).toList();
        List<RetrievedChunk> fused = RrfFusion.fuse(List.of(keywordRanked, vectorRanked), rrfK);

        Map<Long, Double> keywordScores = new HashMap<>();
        Map<Long, Double> vectorScores = new HashMap<>();
        Map<Long, RetrievedChunk> refs = new HashMap<>();
        for (Scored hit : keywordHits) {
            keywordScores.put(hit.chunk().chunkId(), hit.score());
            refs.putIfAbsent(hit.chunk().chunkId(), hit.chunk());
        }
        for (Scored hit : vectorHits) {
            vectorScores.put(hit.chunk().chunkId(), hit.score());
            refs.putIfAbsent(hit.chunk().chunkId(), hit.chunk());
        }

        List<ScoredResult> scored = new ArrayList<>();
        double topScore = 0.0;
        for (RetrievedChunk chunk : fused) {
            double score = blend(keywordScores.getOrDefault(chunk.chunkId(), 0.0),
                    vectorScores.getOrDefault(chunk.chunkId(), 0.0));
            topScore = Math.max(topScore, score);
            scored.add(new ScoredResult(chunk, score));
        }
        double floor = Math.max(minScore, topScore * scoreFloorRatio);
        List<RetrievedChunk> result = new ArrayList<>();
        for (ScoredResult item : scored) {
            if (item.score() < floor) {
                continue;
            }
            RetrievedChunk ref = refs.get(item.chunk().chunkId());
            result.add(new RetrievedChunk(ref.chunkId(), ref.docId(), ref.chunkNo(), ref.chapter(),
                    ref.contentType(), ref.content(), round(item.score()), null));
            if (result.size() >= topK) {
                break;
            }
        }
        if (rerankClient != null && !result.isEmpty()) {
            return rerankClient.rerank(query, result, topK);
        }
        return result;
    }

    /** 路 A：BM25 match，_score 除以本次最高分归一化 */
    private List<Scored> searchKeyword(String query) {
        try {
            Map<String, Object> titleMatch = Map.of("match", Map.of("title", Map.of("query", query, "boost", 2.0)));
            Map<String, Object> contentMatch = Map.of("match", Map.of("content", Map.of("query", query)));
            Map<String, Object> bool = Map.of("should", List.of(titleMatch, contentMatch),
                    "minimum_should_match", 1);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("size", topK * candidateMultiplier);
            body.put("query", Map.of("bool", bool));
            body.put("_source", SOURCE_FIELDS);
            List<JsonNode> hits = parseHits(es.search(mapper.writeValueAsString(body)));
            return normalizeBm25(hits);
        } catch (Exception e) {
            log.warn("ES 关键词路检索失败: {}", e.toString());
            return List.of();
        }
    }

    /** 路 B：kNN 稠密向量召回；ES cosine similarity 的 _score = (1+cos)/2，还原为 cos */
    private List<Scored> searchVector(String query) {
        if (embeddingClient == null) {
            return List.of();
        }
        float[] vector;
        try {
            vector = embeddingClient.embed(query);
        } catch (Exception e) {
            log.warn("问句向量化失败，本次仅关键词路: {}", e.toString());
            return List.of();
        }
        if (vector == null || vector.length == 0) {
            return List.of();
        }
        try {
            List<Float> queryVector = new ArrayList<>(vector.length);
            for (float v : vector) {
                queryVector.add(v);
            }
            Map<String, Object> knn = new LinkedHashMap<>();
            knn.put("field", "emb");
            knn.put("query_vector", queryVector);
            knn.put("k", knnK);
            knn.put("num_candidates", numCandidates);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("size", knnK);
            body.put("knn", knn);
            body.put("_source", SOURCE_FIELDS);
            List<JsonNode> hits = parseHits(es.search(mapper.writeValueAsString(body)));
            List<Scored> out = new ArrayList<>();
            for (JsonNode hit : hits) {
                RetrievedChunk chunk = toChunk(hit.path("_source"), hit.path("_id").asText(""));
                if (chunk != null) {
                    out.add(new Scored(chunk, round(clamp(2.0 * hit.path("_score").asDouble(0.0) - 1.0))));
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("ES 向量路检索失败，本次仅关键词路: {}", e.toString());
            return List.of();
        }
    }

    private List<JsonNode> parseHits(String responseBody) {
        JsonNode hits = mapper.readTree(responseBody).path("hits").path("hits");
        if (!hits.isArray()) {
            return List.of();
        }
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode hit : hits) {
            out.add(hit);
        }
        return out;
    }

    private List<Scored> normalizeBm25(List<JsonNode> hits) {
        double maxScore = 0.0;
        for (JsonNode hit : hits) {
            maxScore = Math.max(maxScore, hit.path("_score").asDouble(0.0));
        }
        if (maxScore <= 0.0) {
            maxScore = 1.0;
        }
        List<Scored> out = new ArrayList<>();
        for (JsonNode hit : hits) {
            RetrievedChunk chunk = toChunk(hit.path("_source"), hit.path("_id").asText(""));
            if (chunk != null) {
                out.add(new Scored(chunk, round(clamp(hit.path("_score").asDouble(0.0) / maxScore))));
            }
        }
        return out;
    }

    private static RetrievedChunk toChunk(JsonNode source, String docIdFallback) {
        if (source == null || !source.isObject()) {
            return null;
        }
        String content = source.path("content").asText("");
        if (content.isBlank()) {
            return null;
        }
        long chunkId = source.path("chunk_id").asLong(parseLongLoose(docIdFallback, 0L));
        long docId = source.path("doc_id").asLong(0L);
        Integer chunkNo = source.path("chunk_no").isNumber() ? source.path("chunk_no").asInt() : null;
        String chapter = source.path("chapter").isString() ? source.path("chapter").asText() : null;
        Integer contentType = source.path("content_type").isNumber() ? source.path("content_type").asInt() : null;
        return new RetrievedChunk(chunkId, docId, chunkNo, chapter, contentType, content, 0.0, null);
    }

    private double blend(double keyword, double vector) {
        double kw = keyword > 0 ? (1.0 - vectorWeight) : 0.0;
        double vw = vector > 0 ? vectorWeight : 0.0;
        double total = kw + vw;
        if (total == 0.0) {
            return 0.0;
        }
        return (keyword * kw + vector * vw) / total;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static long parseLongLoose(String text, long defaultValue) {
        try {
            return Long.parseLong(text);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private static double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private record Scored(RetrievedChunk chunk, double score) {
    }

    private record ScoredResult(RetrievedChunk chunk, double score) {
    }
}
