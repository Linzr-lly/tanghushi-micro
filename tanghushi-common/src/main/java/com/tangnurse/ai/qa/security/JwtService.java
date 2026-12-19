package com.tangnurse.ai.qa.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 轻量 JWT（HS256）签发与校验。
 * 不引入 jjwt，避免与 Spring Boot 4 的 Jackson 3 产生 Jackson 2/3 依赖冲突。
 */
@Service
@ConditionalOnProperty(name = "tangnurse.security.enabled", havingValue = "true", matchIfMissing = true)
public class JwtService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final String HMAC_ALG = "HmacSHA256";

    private final byte[] secret;
    private final long ttlSeconds;

    public JwtService(@Value("${tangnurse.security.jwt.secret:}") String secret,
                      @Value("${tangnurse.security.jwt.ttl-minutes:120}") long ttlMinutes) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("tangnurse.security.jwt.secret 至少需要 32 个字符（生产环境请设置 JWT_SECRET）");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlMinutes * 60L;
    }

    public String issue(long userId, String username) {
        long now = System.currentTimeMillis() / 1000L;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", username);
        payload.put("uid", userId);
        payload.put("iat", now);
        payload.put("exp", now + ttlSeconds);
        String header = encode(MAPPER.writeValueAsString(Map.of("alg", "HS256", "typ", "JWT")));
        String body = encode(MAPPER.writeValueAsString(payload));
        String signingInput = header + "." + body;
        return signingInput + "." + encode(hmac(signingInput));
    }

    public long ttlSeconds() {
        return ttlSeconds;
    }

    public Optional<AuthenticatedUser> verify(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            return Optional.empty();
        }
        byte[] expected = hmac(parts[0] + "." + parts[1]);
        byte[] actual;
        try {
            actual = DECODER.decode(parts[2]);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(expected, actual)) {
            return Optional.empty();
        }
        try {
            JsonNode node = MAPPER.readTree(DECODER.decode(parts[1]));
            long exp = node.path("exp").asLong(0L);
            if (exp <= System.currentTimeMillis() / 1000L || !node.has("uid")) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedUser(node.path("uid").asLong(), node.path("sub").asText("")));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static String encode(String value) {
        return ENCODER.encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String encode(byte[] value) {
        return ENCODER.encodeToString(value);
    }

    private byte[] hmac(String input) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secret, HMAC_ALG));
            return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }
}
