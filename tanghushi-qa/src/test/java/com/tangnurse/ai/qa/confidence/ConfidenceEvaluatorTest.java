package com.tangnurse.ai.qa.confidence;

import com.tangnurse.ai.qa.config.QaProperties;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ConfidenceEvaluatorTest {

    private final ConfidenceEvaluator evaluator = new ConfidenceEvaluator(new QaProperties());

    @Test
    void emptyChunksFallback() {
        ConfidenceResult result = evaluator.evaluate("血糖高能吃粥吗", List.of("血糖"), List.of());

        assertThat(result.score()).isZero();
        assertThat(result.strongGrounding()).isFalse();
        assertThat(result.fallback()).isTrue();
    }

    @Test
    void strongGroundingPasses() {
        List<RetrievedChunk> chunks = List.of(
                RetrievedChunk.of(1, 100, "高血糖患者早餐不建议喝白粥", 0.8, 0.8));

        ConfidenceResult result = evaluator.evaluate("血糖", List.of("血糖"), chunks);

        assertThat(result.lexicalCoverage()).isCloseTo(1.0, within(0.0001));
        assertThat(result.semanticScore()).isCloseTo(0.8, within(0.0001));
        assertThat(result.meanScore()).isCloseTo(0.8, within(0.0001));
        assertThat(result.score()).isCloseTo(0.9, within(0.0001));
        assertThat(result.strongGrounding()).isTrue();
        assertThat(result.fallback()).isFalse();
    }

    @Test
    void lowConfidenceFallsBack() {
        List<RetrievedChunk> chunks = List.of(
                RetrievedChunk.of(1, 100, "高血糖患者早餐不建议喝白粥", 0.2, 0.2));

        ConfidenceResult result = evaluator.evaluate("跑步吗", List.of(), chunks);

        assertThat(result.lexicalCoverage()).isZero();
        assertThat(result.score()).isCloseTo(0.1, within(0.0001));
        assertThat(result.strongGrounding()).isFalse();
        assertThat(result.fallback()).isTrue();
    }

    @Test
    void rerankScorePreferredOverSemanticScore() {
        List<RetrievedChunk> chunks = List.of(
                RetrievedChunk.of(1, 100, "血糖记录", 0.30, 0.90),
                RetrievedChunk.of(2, 101, "血糖饮食", 0.50, 0.40));

        ConfidenceResult result = evaluator.evaluate("血糖", List.of("血糖"), chunks);

        assertThat(result.semanticScore()).isCloseTo(0.90, within(0.0001));
        assertThat(result.meanScore()).isCloseTo(0.65, within(0.0001));
        assertThat(result.score()).isCloseTo(0.8875, within(0.0001));
    }

    @Test
    void nullQuestionAndKeywordsStillEvaluated() {
        List<RetrievedChunk> chunks = List.of(
                RetrievedChunk.of(1, 100, "血糖记录", 0.6));

        ConfidenceResult result = evaluator.evaluate(null, null, chunks);

        assertThat(result.lexicalCoverage()).isZero();
        assertThat(result.score()).isCloseTo(0.3, within(0.0001));
        assertThat(result.fallback()).isTrue();
    }

    @Test
    void rewriteKeywordsRaiseCoverage() {
        List<RetrievedChunk> chunks = List.of(
                RetrievedChunk.of(1, 100, "高血糖患者早餐不建议喝白粥，粥升糖指数较高", 0.85, 0.85));
        String question = "早上血糖高能吃粥吗";

        ConfidenceResult withoutKeywords = evaluator.evaluate(question, List.of(), chunks);
        ConfidenceResult withKeywords = evaluator.evaluate(question, List.of("高血糖", "早餐", "粥"), chunks);

        assertThat(withKeywords.lexicalCoverage()).isGreaterThan(withoutKeywords.lexicalCoverage());
        assertThat(withKeywords.score()).isGreaterThan(withoutKeywords.score());
        assertThat(withKeywords.fallback()).isFalse();
    }
}
