package com.tangnurse.ai.qa.service;

import com.tangnurse.ai.qa.confidence.ConfidenceEvaluator;
import com.tangnurse.ai.qa.confidence.FallbackAnswerFactory;
import com.tangnurse.ai.qa.config.QaProperties;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rewrite.QueryRewriter;
import com.tangnurse.ai.qa.rewrite.RewriteResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QaGuardServiceTest {

    private static final QueryRewriter REWRITER = question ->
            new RewriteResult(question, "高血糖 早餐 饮食 粥", List.of("高血糖", "早餐", "粥"), false, null);

    private final QaGuardService service = new QaGuardService(
            REWRITER,
            (original, rewritten, keywords) -> List.of(),
            new ConfidenceEvaluator(new QaProperties()),
            new FallbackAnswerFactory());

    @Test
    void groundedQuestionIsAllowed() {
        QaGuardService grounded = new QaGuardService(
                REWRITER,
                (original, rewritten, keywords) -> List.of(
                        RetrievedChunk.of(1, 100, "高血糖患者早餐不建议喝白粥，粥升糖指数较高", 0.9, 0.9)),
                new ConfidenceEvaluator(new QaProperties()),
                new FallbackAnswerFactory());

        QaDecision decision = grounded.decide("早上血糖高能吃粥吗");

        assertThat(decision.answerAllowed()).isTrue();
        assertThat(decision.fallbackAnswer()).isNull();
        assertThat(decision.confidence().fallback()).isFalse();
        assertThat(decision.highRisk()).isFalse();
        assertThat(decision.riskTip()).isNotBlank();
    }

    @Test
    void noRecallFallsBack() {
        QaDecision decision = service.decide("早上血糖高能吃粥吗");

        assertThat(decision.answerAllowed()).isFalse();
        assertThat(decision.fallbackAnswer()).contains("知识库");
        assertThat(decision.chunks()).isEmpty();
        assertThat(decision.rewrite().keywords()).containsExactly("高血糖", "早餐", "粥");
    }

    @Test
    void highRiskFallbackUsesStrictTemplate() {
        QaDecision decision = service.decide("胰岛素剂量是多少");

        assertThat(decision.highRisk()).isTrue();
        assertThat(decision.answerAllowed()).isFalse();
        assertThat(decision.fallbackAnswer()).contains("用药剂量").contains("就医");
    }

    @Test
    void highRiskWithStrongEvidenceIsStillAllowedButFlagged() {
        QaGuardService grounded = new QaGuardService(
                REWRITER,
                (original, rewritten, keywords) -> List.of(
                        RetrievedChunk.of(1, 200, "胰岛素剂量调整需遵医嘱，不可自行加量", 0.92, 0.92)),
                new ConfidenceEvaluator(new QaProperties()),
                new FallbackAnswerFactory());

        QaDecision decision = grounded.decide("胰岛素剂量是多少");

        assertThat(decision.highRisk()).isTrue();
        assertThat(decision.answerAllowed()).isTrue();
        assertThat(decision.fallbackAnswer()).isNull();
    }
}
