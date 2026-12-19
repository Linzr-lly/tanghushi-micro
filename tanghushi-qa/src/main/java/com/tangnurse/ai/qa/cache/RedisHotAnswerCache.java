package com.tangnurse.ai.qa.cache;

import com.tangnurse.ai.qa.model.CiteItem;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Redis 高频问答缓存：qa:hotfreq:{hash} 计数，达到阈值后写 qa:hot:{hash}（JSON，TTL 120 分钟）。
 */
public class RedisHotAnswerCache implements HotAnswerCache {

    private static final String HOT_PREFIX = "qa:hot:";
    private static final String FREQ_PREFIX = "qa:hotfreq:";

    private final StringRedisTemplate redis;
    private final int freqThreshold;
    private final Duration ttl;
    private final ObjectMapper mapper = new ObjectMapper();

    public RedisHotAnswerCache(StringRedisTemplate redis, int freqThreshold, Duration ttl) {
        this.redis = redis;
        this.freqThreshold = Math.max(1, freqThreshold);
        this.ttl = ttl;
    }

    @Override
    public Optional<CachedAnswer> get(String cacheKey) {
        String raw = redis.opsForValue().get(HOT_PREFIX + cacheKey);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            JsonNode root = mapper.readTree(raw);
            String answer = root.path("answer").asText("");
            boolean degraded = root.path("degraded").asBoolean(false);
            double score = root.path("score").asDouble(0.0);
            List<CiteItem> cites = new ArrayList<>();
            JsonNode arr = root.path("cites");
            if (arr.isArray()) {
                for (JsonNode c : arr) {
                    cites.add(new CiteItem(
                            c.path("docId").asLong(),
                            c.path("chunkId").asLong(),
                            c.path("chunkNo").isNumber() ? c.path("chunkNo").asInt() : null,
                            c.path("chapter").isString() ? c.path("chapter").asText() : null,
                            c.path("contentType").isNumber() ? c.path("contentType").asInt() : null,
                            c.path("score").asDouble(0.0)));
                }
            }
            return Optional.of(new CachedAnswer(answer, cites, degraded, score));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    @Override
    public void record(String cacheKey, CachedAnswer answer) {
        Long count = redis.opsForValue().increment(FREQ_PREFIX + cacheKey);
        if (count != null && count == 1L) {
            redis.expire(FREQ_PREFIX + cacheKey, Duration.ofHours(24));
        }
        if (count != null && count >= freqThreshold) {
            redis.opsForValue().set(HOT_PREFIX + cacheKey, toJson(answer), ttl);
        }
    }

    @Override
    public void clear() {
        for (String pattern : new String[]{HOT_PREFIX + "*", FREQ_PREFIX + "*"}) {
            var keys = redis.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
        }
    }

    private String toJson(CachedAnswer answer) {
        List<Map<String, Object>> cites = new ArrayList<>();
        for (CiteItem c : answer.cites()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("docId", c.docId());
            item.put("chunkId", c.chunkId());
            item.put("chunkNo", c.chunkNo());
            item.put("chapter", c.chapter());
            item.put("contentType", c.contentType());
            item.put("score", c.score());
            cites.add(item);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("answer", answer.answer());
        root.put("cites", cites);
        root.put("degraded", answer.degraded());
        root.put("score", answer.confidenceScore());
        return mapper.writeValueAsString(root);
    }
}
