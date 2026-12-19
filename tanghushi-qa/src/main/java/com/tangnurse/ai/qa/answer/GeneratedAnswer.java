package com.tangnurse.ai.qa.answer;

import java.util.List;

/**
 * @param degraded true 表示未经过大模型生成（抽取式摘录或兜底）
 * @param mode     llm | extractive
 */
public record GeneratedAnswer(String content, List<Long> citedChunkIds, boolean degraded, String mode) {

    public GeneratedAnswer {
        citedChunkIds = citedChunkIds == null ? List.of() : List.copyOf(citedChunkIds);
    }
}
