package com.tangnurse.ai.qa.rerank;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 百炼 gte-rerank 交叉编码精排（第三方接口），失败自动降级为原排序。
 */
public class DashScopeRerankClient implements RerankClient {

    private static final Logger log = LoggerFactory.getLogger(DashScopeRerankClient.class);
    private static final String ENDPOINT = "https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank";

    private final String apiKey;
    private final String model;
    private final long timeoutMs;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public DashScopeRerankClient(String apiKey, String model, long timeoutMs) {
        this.apiKey = apiKey;
        this.model = model;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public List<RetrievedChunk> rerank(String query, List<RetrievedChunk> chunks, int topN) {
        if (chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        int n = Math.min(Math.max(1, topN), chunks.size());
        try {
            Map<String, Object> input = new LinkedHashMap<>();
            input.put("query", query);
            input.put("documents", chunks.stream().map(RetrievedChunk::content).toList());
            Map<String, Object> parameters = new LinkedHashMap<>();
            parameters.put("top_n", n);
            parameters.put("return_documents", false);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("input", input);
            body.put("parameters", parameters);

            HttpRequest request = HttpRequest.newBuilder(URI.create(ENDPOINT))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("gte-rerank 返回 {}，降级为原排序", response.statusCode());
                return fallback(chunks, n);
            }
            JsonNode results = mapper.readTree(response.body()).path("output").path("results");
            if (!results.isArray() || results.isEmpty()) {
                return fallback(chunks, n);
            }
            List<IndexedScore> scored = new ArrayList<>();
            for (JsonNode item : results) {
                int index = item.path("index").asInt(-1);
                double score = item.path("relevance_score").asDouble(-1.0);
                if (index >= 0 && index < chunks.size() && score >= 0.0) {
                    scored.add(new IndexedScore(index, score));
                }
            }
            if (scored.isEmpty()) {
                return fallback(chunks, n);
            }
            scored.sort(Comparator.comparingDouble(IndexedScore::score).reversed());
            List<RetrievedChunk> out = new ArrayList<>(scored.size());
            for (IndexedScore s : scored) {
                out.add(chunks.get(s.index()).withRerankScore(s.score()));
            }
            return out;
        } catch (Exception e) {
            log.warn("gte-rerank 调用异常，降级为原排序: {}", e.toString());
            return fallback(chunks, n);
        }
    }

    private List<RetrievedChunk> fallback(List<RetrievedChunk> chunks, int n) {
        return List.copyOf(chunks.subList(0, n));
    }

    private record IndexedScore(int index, double score) {
    }
}
