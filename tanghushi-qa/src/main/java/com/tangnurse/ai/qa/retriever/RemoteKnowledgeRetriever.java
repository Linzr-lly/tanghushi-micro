package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.List;

/**
 * 通过 HTTP 调用 knowledge-service 的检索实现。
 * 服务端不可达/超时/坏响应时降级到本地内存检索，保证问答链路不中断（C-1 的降级边界）。
 */
public class RemoteKnowledgeRetriever implements KnowledgeRetriever {

    private static final Logger log = LoggerFactory.getLogger(RemoteKnowledgeRetriever.class);

    private final RestClient client;
    private final KnowledgeRetriever fallback;
    private final String url;

    public RemoteKnowledgeRetriever(String url, KnowledgeRetriever fallback) {
        this.url = url;
        this.fallback = fallback;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        log.info("知识检索走远程服务: {}（connect=2s, read=3s）", url);
    }

    @Override
    public List<RetrievedChunk> retrieve(String originalQuestion, String rewrittenQuestion, List<String> keywords) {
        try {
            RetrieveRequest request = new RetrieveRequest(originalQuestion, rewrittenQuestion, keywords, 8);
            RetrievedChunk[] body = client.post()
                    .uri("/internal/v1/retrieve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(RetrievedChunk[].class);
            if (body == null) {
                throw new IllegalStateException("empty response body");
            }
            return Arrays.asList(body);
        } catch (Exception e) {
            log.warn("远程检索失败，降级为本地内存检索: {}", e.toString());
            return fallback.retrieve(originalQuestion, rewrittenQuestion, keywords);
        }
    }
}
