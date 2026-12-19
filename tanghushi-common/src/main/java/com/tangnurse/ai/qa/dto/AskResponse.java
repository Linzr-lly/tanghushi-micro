package com.tangnurse.ai.qa.dto;

import com.tangnurse.ai.qa.model.CiteItem;

import java.util.List;

/**
 * 问答响应：answer / citeList / riskTip 对齐《表述文档》4.3.3；其余字段为可观测性补充。
 * answerMode: llm | extractive | fallback | cache
 */
public record AskResponse(
        long sessionId,
        long messageId,
        String answer,
        List<CiteItem> citeList,
        String riskTip,
        boolean degraded,
        String answerMode,
        double confidenceScore) {

    public AskResponse {
        citeList = citeList == null ? List.of() : List.copyOf(citeList);
    }
}
