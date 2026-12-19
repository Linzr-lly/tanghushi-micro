package com.tangnurse.ai.qa.retriever;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * 极简 Elasticsearch REST 客户端（JDK HttpClient，不引入 spring-data-elasticsearch）。
 * 覆盖索引存在性检查、建索引、_count、_bulk、_refresh、_search；失败抛异常由调用方降级。
 */
public class EsRestClient {

    private final String baseUrl;
    private final String index;
    private final String authorization;
    private final long timeoutMs;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public EsRestClient(String url, String index, String username, String password, long timeoutMs) {
        this.baseUrl = trimTrailingSlash(url);
        this.index = index;
        this.timeoutMs = Math.max(1L, timeoutMs);
        this.authorization = (username == null || username.isBlank())
                ? null
                : "Basic " + Base64.getEncoder().encodeToString(
                        (username + ":" + (password == null ? "" : password)).getBytes(StandardCharsets.UTF_8));
    }

    public boolean indexExists() {
        return send("HEAD", "/" + index, null, null).statusCode() == 200;
    }

    public void createIndex(String mappingJson) {
        HttpResponse<String> response = send("PUT", "/" + index, mappingJson, "application/json");
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("ES 建索引失败 " + response.statusCode() + ": " + response.body());
        }
    }

    public long count() {
        HttpResponse<String> response = send("GET", "/" + index + "/_count", null, null);
        if (response.statusCode() != 200) {
            throw new IllegalStateException("ES _count 返回 " + response.statusCode());
        }
        return mapper.readTree(response.body()).path("count").asLong(0L);
    }

    /** ndjson 为 _bulk 请求体（index 行 + 文档行交替，末尾必须有换行） */
    public void bulk(String ndjson) {
        HttpResponse<String> response = send("POST", "/_bulk", ndjson, "application/x-ndjson");
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("ES _bulk 返回 " + response.statusCode());
        }
        JsonNode root = mapper.readTree(response.body());
        if (root.path("errors").asBoolean(false)) {
            throw new IllegalStateException("ES _bulk 存在失败项: " + root.path("items").toString().substring(0,
                    Math.min(300, root.path("items").toString().length())));
        }
    }

    public void refresh() {
        send("POST", "/" + index + "/_refresh", null, null);
    }

    /** 返回 _search 原始响应体，非 200 抛异常 */
    public String search(String body) {
        HttpResponse<String> response = send("POST", "/" + index + "/_search", body, "application/json");
        if (response.statusCode() != 200) {
            throw new IllegalStateException("ES _search 返回 " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }

    private HttpResponse<String> send(String method, String path, String body, String contentType) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Accept", "application/json");
            if (authorization != null) {
                builder.header("Authorization", authorization);
            }
            if (body != null) {
                builder.header("Content-Type", contentType == null ? "application/json" : contentType);
            }
            builder.method(method, body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("ES 请求失败 " + method + " " + path + ": " + e, e);
        }
    }

    private static String trimTrailingSlash(String url) {
        return url == null || url.endsWith("/") ? (url == null ? "" : url.substring(0, url.length() - 1)) : url;
    }
}
