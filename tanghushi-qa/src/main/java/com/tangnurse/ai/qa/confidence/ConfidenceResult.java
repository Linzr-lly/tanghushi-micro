package com.tangnurse.ai.qa.confidence;

/**
 * 置信度评估结果。
 * strongGrounding=true 表示证据强接地，跳过兜底；fallback=true 表示证据不足，必须返回兜底回复。
 */
public record ConfidenceResult(
        double score,
        double lexicalCoverage,
        double semanticScore,
        double meanScore,
        boolean strongGrounding,
        boolean fallback) {
}
