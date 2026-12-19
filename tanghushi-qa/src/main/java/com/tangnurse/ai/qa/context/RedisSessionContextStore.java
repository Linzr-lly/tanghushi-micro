package com.tangnurse.ai.qa.context;

import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Redis 会话上下文：key qa:ctx:{sessionId}，List 存最近 20 轮 JSON，TTL 默认 30 分钟。
 */
public class RedisSessionContextStore implements SessionContextStore {

    private static final String KEY_PREFIX = "qa:ctx:";
    private static final int MAX_STORED_TURNS = 20;

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final ObjectMapper mapper = new ObjectMapper();

    public RedisSessionContextStore(StringRedisTemplate redis, Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    @Override
    public List<Turn> load(long sessionId, int maxTurns) {
        List<String> raw = redis.opsForList().range(key(sessionId), -Math.max(1, maxTurns), -1);
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<Turn> turns = new ArrayList<>(raw.size());
        for (String item : raw) {
            try {
                JsonNode node = mapper.readTree(item);
                turns.add(new Turn(node.path("q").asText(""), node.path("a").asText("")));
            } catch (Exception ignored) {
                // 单条损坏不影响整体上下文
            }
        }
        return turns;
    }

    @Override
    public void append(long sessionId, String question, String answer) {
        String key = key(sessionId);
        String payload = mapper.writeValueAsString(Map.of("q", question, "a", answer));
        redis.opsForList().rightPush(key, payload);
        redis.opsForList().trim(key, -MAX_STORED_TURNS, -1);
        redis.expire(key, ttl);
    }

    private static String key(long sessionId) {
        return KEY_PREFIX + sessionId;
    }
}
