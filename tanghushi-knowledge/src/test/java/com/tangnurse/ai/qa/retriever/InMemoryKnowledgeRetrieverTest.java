package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rerank.RerankClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryKnowledgeRetrieverTest {

    private static final List<InMemoryKnowledgeRetriever.KnowledgeChunk> CHUNKS = List.of(
            new InMemoryKnowledgeRetriever.KnowledgeChunk(1L, 1, "糖尿病早餐能不能吃粥", "第二章 饮食治疗", 3,
                    "糖尿病患者早上血糖高时能不能吃粥：不建议喝白粥，白粥升糖指数高。"),
            new InMemoryKnowledgeRetriever.KnowledgeChunk(2L, 1, "运动建议", "第三章 运动治疗", 3,
                    "每周至少 150 分钟中等强度的有氧运动，如快走、骑车。"));

    @Test
    void retrievesMostRelevantChunkFirst() {
        InMemoryKnowledgeRetriever retriever = new InMemoryKnowledgeRetriever(CHUNKS, null, 5, 60);

        List<RetrievedChunk> result = retriever.retrieve("早上血糖高能吃粥吗", "早上血糖高能吃粥吗", List.of());

        assertThat(result).isNotEmpty();
        assertThat(result.get(0).chunkId()).isEqualTo(1001L);
        assertThat(result.get(0).semanticScore()).isGreaterThan(0.2);
    }

    @Test
    void blankQuestionReturnsEmpty() {
        InMemoryKnowledgeRetriever retriever = new InMemoryKnowledgeRetriever(CHUNKS, null, 5, 60);

        assertThat(retriever.retrieve("  ", " ", List.of())).isEmpty();
        assertThat(retriever.retrieve(null, null, null)).isEmpty();
    }

    @Test
    void appliesRerankClientOverResults() {
        RerankClient rerankClient = (query, chunks, topN) ->
                chunks.stream().map(chunk -> chunk.withRerankScore(0.88)).toList();
        InMemoryKnowledgeRetriever retriever = new InMemoryKnowledgeRetriever(CHUNKS, rerankClient, 5, 60);

        List<RetrievedChunk> result = retriever.retrieve("早上血糖高能吃粥吗", "早上血糖高能吃粥吗", List.of());

        assertThat(result).isNotEmpty();
        assertThat(result.get(0).rerankScore()).isEqualTo(0.88);
    }

    @Test
    void unrelatedQuestionReturnsEmptyOrLowScore() {
        InMemoryKnowledgeRetriever retriever = new InMemoryKnowledgeRetriever(CHUNKS, null, 5, 60);

        List<RetrievedChunk> result = retriever.retrieve("汽车轮胎多久换一次", "汽车轮胎多久换一次", List.of());

        assertThat(result).allMatch(chunk -> chunk.semanticScore() < 0.3);
    }
}
