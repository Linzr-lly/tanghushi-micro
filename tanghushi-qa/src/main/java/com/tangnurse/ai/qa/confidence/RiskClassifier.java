package com.tangnurse.ai.qa.confidence;

import java.util.List;

/**
 * 高风险问题识别：用药剂量、急症判断走独立严格模板，只给科普与就医建议。
 */
public final class RiskClassifier {

    private static final List<String> HIGH_RISK_KEYWORDS = List.of(
            "剂量", "吃几片", "吃几粒", "几粒", "多少单位", "加量", "减量", "停药", "换药",
            "昏迷", "晕倒", "抽搐", "意识不清", "呼吸困难", "胸痛", "急救", "抢救", "休克", "酮症酸中毒"
    );

    private RiskClassifier() {
    }

    public static boolean isHighRisk(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        String normalized = question.replaceAll("\\s+", "").toLowerCase();
        for (String keyword : HIGH_RISK_KEYWORDS) {
            if (normalized.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}
