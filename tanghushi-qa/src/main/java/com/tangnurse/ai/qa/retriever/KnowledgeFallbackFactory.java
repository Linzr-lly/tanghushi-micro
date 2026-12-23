package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;

import java.util.List;

/**
 * Feign 调用失败时向上抛出不可用信号，由 Resilience4j 统计失败并触发熔断，
 * 真正的本地内存降级由 {@link RemoteKnowledgeRetriever} 统一执行。
 */
public class KnowledgeFallbackFactory implements FallbackFactory<KnowledgeRetrieverClient> {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeFallbackFactory.class);

    public KnowledgeFallbackFactory(KnowledgeRetriever fallback) {
        // 保留 C-4a 构造签名兼容；降级职责已上移到 RemoteKnowledgeRetriever
    }

    @Override
    public KnowledgeRetrieverClient create(Throwable cause) {
        log.warn("OpenFeign 调用 knowledge-service 失败，上报熔断状态机: {}", cause.toString());
        return new KnowledgeRetrieverClient() {
            @Override
            public List<RetrievedChunk> retrieve(RetrieveRequest request) {
                throw new KnowledgeRemoteUnavailableException(cause);
            }
        };
    }
}
