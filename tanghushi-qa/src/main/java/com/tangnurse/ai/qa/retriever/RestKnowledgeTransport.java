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

/** C-1 基线：RestClient 直连 knowledge-service URL，connect=2s / read=3s。 */
public class RestKnowledgeTransport implements KnowledgeTransport {

    private static final Logger log = LoggerFactory.getLogger(RestKnowledgeTransport.class);

    private final RestClient client;
    private final String url;

    public RestKnowledgeTransport(String url) {
        this.url = url;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        log.info("知识检索走远程服务 REST: {}（connect=2s, read=3s）", url);
    }

    @Override
    public List<RetrievedChunk> retrieve(RetrieveRequest request) {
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
    }

    @Override
    public String description() {
        return "rest:" + url;
    }
}
