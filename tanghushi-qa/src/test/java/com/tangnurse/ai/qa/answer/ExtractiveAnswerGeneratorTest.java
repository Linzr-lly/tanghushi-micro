package com.tangnurse.ai.qa.answer;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rewrite.RewriteResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractiveAnswerGeneratorTest {

    private final ExtractiveAnswerGenerator generator = new ExtractiveAnswerGenerator();

    @Test
    void buildsAnswerWithCitations() {
        AnswerRequest request = new AnswerRequest("q", RewriteResult.identity("q", "test"),
                List.of(RetrievedChunk.of(11, 1, "第一种说法", 0.8), RetrievedChunk.of(12, 1, "第二种说法", 0.7)),
                List.of(), false);

        GeneratedAnswer answer = generator.generate(request);

        assertThat(answer.content()).contains("第一种说法").contains("[1]").contains("第二种说法").contains("[2]");
        assertThat(answer.citedChunkIds()).containsExactly(11L, 12L);
        assertThat(answer.degraded()).isTrue();
        assertThat(answer.mode()).isEqualTo("extractive");
    }

    @Test
    void dropsWeakChunksRelativeToTop() {
        AnswerRequest request = new AnswerRequest("q", RewriteResult.identity("q", "test"),
                List.of(RetrievedChunk.of(11, 1, "相关片段内容", 0.69), RetrievedChunk.of(12, 1, "弱相关片段内容", 0.12)),
                List.of(), false);

        GeneratedAnswer answer = generator.generate(request);

        assertThat(answer.citedChunkIds()).containsExactly(11L);
        assertThat(answer.content()).doesNotContain("弱相关片段内容");
    }

    @Test
    void highRiskAddsWarning() {
        AnswerRequest request = new AnswerRequest("q", RewriteResult.identity("q", "test"),
                List.of(RetrievedChunk.of(11, 1, "片段内容", 0.8)), List.of(), true);

        GeneratedAnswer answer = generator.generate(request);

        assertThat(answer.content()).contains("立即咨询医生");
    }

    @Test
    void emptyChunksReturnsNotFoundText() {
        AnswerRequest request = new AnswerRequest("q", RewriteResult.identity("q", "test"), List.of(), List.of(), false);

        GeneratedAnswer answer = generator.generate(request);

        assertThat(answer.content()).contains("暂未找到");
        assertThat(answer.citedChunkIds()).isEmpty();
    }
}
