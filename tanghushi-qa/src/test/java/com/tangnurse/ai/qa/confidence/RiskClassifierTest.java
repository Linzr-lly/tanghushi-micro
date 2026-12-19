package com.tangnurse.ai.qa.confidence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RiskClassifierTest {

    @Test
    void dosageQuestionIsHighRisk() {
        assertThat(RiskClassifier.isHighRisk("胰岛素剂量怎么调整")).isTrue();
        assertThat(RiskClassifier.isHighRisk("二甲双胍一天吃几片")).isTrue();
    }

    @Test
    void emergencyQuestionIsHighRisk() {
        assertThat(RiskClassifier.isHighRisk("家人突然昏迷怎么办")).isTrue();
        assertThat(RiskClassifier.isHighRisk("出现酮症酸中毒要先做什么")).isTrue();
    }

    @Test
    void generalQuestionIsNotHighRisk() {
        assertThat(RiskClassifier.isHighRisk("早上血糖高能吃粥吗")).isFalse();
        assertThat(RiskClassifier.isHighRisk("糖化血红蛋白是什么意思")).isFalse();
    }

    @Test
    void nullAndBlankAreNotHighRisk() {
        assertThat(RiskClassifier.isHighRisk(null)).isFalse();
        assertThat(RiskClassifier.isHighRisk("  ")).isFalse();
    }
}
