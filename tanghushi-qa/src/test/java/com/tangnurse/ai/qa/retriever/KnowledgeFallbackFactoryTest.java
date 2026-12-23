package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 验证 Feign 失败时向上抛可用信号，让 Resilience4j 统计失败并触发熔断。 */
class KnowledgeFallbackFactoryTest {

    @Test
    void fallbackSignalsRemoteUnavailable() {
        KnowledgeRetriever fallback = (q, r, k) -> List.of();
        KnowledgeRetrieverClient client = new KnowledgeFallbackFactory(fallback)
                .create(new RuntimeException("nacos unavailable"));

        assertThatThrownBy(() -> client.retrieve(new RetrieveRequest("任意问题", "任意", List.of("问题"), 8)))
                .isInstanceOf(KnowledgeRemoteUnavailableException.class)
                .hasMessageContaining("nacos unavailable");
    }
}
