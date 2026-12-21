package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;

import java.util.List;

/**
 * Feign 调用失败时的降级：与 C-1 保持一致，退回本地内存检索，而不是把 500 抛给前端。
 */
public class KnowledgeFallbackFactory implements FallbackFactory<KnowledgeRetrieverClient> {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeFallbackFactory.class);

    private final KnowledgeRetriever fallback;

    public KnowledgeFallbackFactory(KnowledgeRetriever fallback) {
        this.fallback = fallback;
    }

    @Override
    public KnowledgeRetrieverClient create(Throwable cause) {
        log.warn("OpenFeign 调用 knowledge-service 失败，降级为本地内存检索: {}", cause.toString());
        return new KnowledgeRetrieverClient() {
            @Override
            public List<RetrievedChunk> retrieve(RetrieveRequest request) {
                return fallback.retrieve(request.originalQuestion(), request.rewrittenQuestion(), request.keywords());
            }
        };
    }
}
