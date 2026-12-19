package com.tangnurse.ai.qa.embedding;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 百炼 text-embedding-v4 向量化（OpenAI 兼容之外的原生 embeddings 接口）。
 * 单次最多 10 条文本，超出自动分批；失败抛 IllegalStateException，由调用方降级。
 */
public class DashScopeEmbeddingClient implements EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(DashScopeEmbeddingClient.class);
    private static final String ENDPOINT =
            "https://dashscope.aliyuncs.com/api/v1/services/embeddings/text-embedding/text-embedding";
    private static final int BATCH_SIZE = 10;

    private final String apiKey;
    private final String model;
    private final int dimension;
    private final long timeoutMs;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public DashScopeEmbeddingClient(String apiKey, String model, int dimension, long timeoutMs) {
        this.apiKey = apiKey;
        this.model = model;
        this.dimension = Math.max(1, dimension);
        this.timeoutMs = timeoutMs;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public float[] embed(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<float[]> batch = embedBatch(List.of(text));
        return batch.isEmpty() ? null : batch.get(0);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        List<float[]> out = new ArrayList<>();
        if (texts == null || texts.isEmpty()) {
            return out;
        }
        for (int from = 0; from < texts.size(); from += BATCH_SIZE) {
            List<String> slice = texts.subList(from, Math.min(texts.size(), from + BATCH_SIZE));
            out.addAll(request(slice));
        }
        return out;
    }

    private List<float[]> request(List<String> texts) {
        try {
            Map<String, Object> input = new LinkedHashMap<>();
            input.put("texts", texts);
            Map<String, Object> parameters = new LinkedHashMap<>();
            parameters.put("dimension", dimension);
            parameters.put("output_type", "dense");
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
                throw new IllegalStateException("百炼 embedding 返回 " + response.statusCode());
            }
            JsonNode embeddings = mapper.readTree(response.body()).path("output").path("embeddings");
            if (!embeddings.isArray() || embeddings.isEmpty()) {
                throw new IllegalStateException("百炼 embedding 响应缺少 output.embeddings");
            }
            List<float[]> out = new ArrayList<>(texts.size());
            for (JsonNode item : embeddings) {
                JsonNode vector = item.path("embedding");
                if (!vector.isArray() || vector.size() != dimension) {
                    throw new IllegalStateException("百炼 embedding 维度不符: " + vector.size());
                }
                float[] values = new float[dimension];
                int i = 0;
                for (JsonNode value : vector) {
                    values[i++] = (float) value.asDouble(0.0);
                }
                out.add(values);
            }
            if (out.size() != texts.size()) {
                throw new IllegalStateException("百炼 embedding 返回条数不符: " + out.size() + "/" + texts.size());
            }
            return out;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("百炼 embedding 调用失败: {}", e.toString());
            throw new IllegalStateException("百炼 embedding 调用失败", e);
        }
    }
}
