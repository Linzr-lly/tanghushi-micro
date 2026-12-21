package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证 Feign 传输实现把 common 契约原样传给客户端。 */
class FeignKnowledgeTransportTest {

    @Test
    void passesRetrieveRequestThrough() {
        AtomicReference<RetrieveRequest> captured = new AtomicReference<>();
        KnowledgeRetrieverClient client = request -> {
            captured.set(request);
            return List.of(RetrievedChunk.of(1001001L, 1001L, "粥与血糖", 0.9));
        };
        FeignKnowledgeTransport transport = new FeignKnowledgeTransport(client);

        List<RetrievedChunk> chunks = transport.retrieve(
                new RetrieveRequest("早上血糖高能吃粥吗", "血糖 粥", List.of("血糖"), 8));

        assertThat(chunks).hasSize(1);
        assertThat(captured.get().originalQuestion()).isEqualTo("早上血糖高能吃粥吗");
        assertThat(captured.get().rewrittenQuestion()).isEqualTo("血糖 粥");
        assertThat(captured.get().keywords()).containsExactly("血糖");
        assertThat(captured.get().topK()).isEqualTo(8);
    }
}
