package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证 Feign 失败时的降级客户端仍返回与 C-1 相同格式的检索结果。 */
class KnowledgeFallbackFactoryTest {

    @Test
    void fallbackDelegatesToLocalRetriever() {
        KnowledgeRetriever fallback = (q, r, k) -> List.of(RetrievedChunk.of(999L, 9L, "降级片段", 0.1));
        KnowledgeRetrieverClient client = new KnowledgeFallbackFactory(fallback)
                .create(new RuntimeException("nacos unavailable"));

        List<RetrievedChunk> chunks = client.retrieve(new RetrieveRequest("任意问题", "任意", List.of("问题"), 8));

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).chunkId()).isEqualTo(999L);
        assertThat(chunks.get(0).content()).isEqualTo("降级片段");
    }
}
