package com.tangnurse.ai.qa.confidence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FallbackAnswerFactoryTest {

    private final FallbackAnswerFactory factory = new FallbackAnswerFactory();

    @Test
    void highRiskMentionsEmergencyAndNoSelfMedication() {
        String answer = factory.build(true);

        assertThat(answer).contains("用药剂量");
        assertThat(answer).contains("就医");
        assertThat(answer).contains("不要自行调整用药");
    }

    @Test
    void generalFallbackMentionsKnowledgeBaseAndDoctor() {
        String answer = factory.build(false);

        assertThat(answer).contains("知识库");
        assertThat(answer).contains("医生");
        assertThat(answer).doesNotContain("用药剂量");
    }

    @Test
    void riskTipIsAlwaysPresent() {
        assertThat(FallbackAnswerFactory.RISK_TIP).contains("健康科普参考").contains("就医");
    }
}
