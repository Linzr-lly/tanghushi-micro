package com.tangnurse.ai.qa.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 智能问答闸门配置：问句改写与置信度兜底。
 * 所有参数均可热调，默认值与《表述文档》4.3.7 一致。
 */
@ConfigurationProperties(prefix = "tangnurse.ai.qa")
public class QaProperties {

    private Rewrite rewrite = new Rewrite();
    private Confidence confidence = new Confidence();

    public Rewrite getRewrite() {
        return rewrite;
    }

    public void setRewrite(Rewrite rewrite) {
        this.rewrite = rewrite;
    }

    public Confidence getConfidence() {
        return confidence;
    }

    public void setConfidence(Confidence confidence) {
        this.confidence = confidence;
    }

    public static class Rewrite {

        private boolean enabled = true;
        private long timeoutMs = 2500L;
        private int maxKeywords = 5;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public int getMaxKeywords() {
            return maxKeywords;
        }

        public void setMaxKeywords(int maxKeywords) {
            this.maxKeywords = maxKeywords;
        }
    }

    public static class Confidence {

        /** 低于该值触发兜底回复，不引用知识库 */
        private double threshold = 0.45;

        /** 词法覆盖率权重 50% */
        private double lexicalWeight = 0.50;

        /** 精排/语义分权重 25% */
        private double semanticWeight = 0.25;

        /** 召回均值权重 25% */
        private double meanWeight = 0.25;

        /** 强接地：语义分下限 */
        private double strongGroundingThreshold = 0.75;

        /** 强接地：词法覆盖率下限 */
        private double strongGroundingLexicalCoverage = 0.60;

        public double getThreshold() {
            return threshold;
        }

        public void setThreshold(double threshold) {
            this.threshold = threshold;
        }

        public double getLexicalWeight() {
            return lexicalWeight;
        }

        public void setLexicalWeight(double lexicalWeight) {
            this.lexicalWeight = lexicalWeight;
        }

        public double getSemanticWeight() {
            return semanticWeight;
        }

        public void setSemanticWeight(double semanticWeight) {
            this.semanticWeight = semanticWeight;
        }

        public double getMeanWeight() {
            return meanWeight;
        }

        public void setMeanWeight(double meanWeight) {
            this.meanWeight = meanWeight;
        }

        public double getStrongGroundingThreshold() {
            return strongGroundingThreshold;
        }

        public void setStrongGroundingThreshold(double strongGroundingThreshold) {
            this.strongGroundingThreshold = strongGroundingThreshold;
        }

        public double getStrongGroundingLexicalCoverage() {
            return strongGroundingLexicalCoverage;
        }

        public void setStrongGroundingLexicalCoverage(double strongGroundingLexicalCoverage) {
            this.strongGroundingLexicalCoverage = strongGroundingLexicalCoverage;
        }
    }
}
