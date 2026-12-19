package com.tangnurse.ai.qa.service;

import com.tangnurse.ai.qa.confidence.ConfidenceResult;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rewrite.RewriteResult;

import java.util.List;

/**
 * 问答闸门决策：answerAllowed=true 才可引用知识库生成回答；
 * 否则必须原样返回 fallbackAnswer，且不调用大模型生成。
 */
public record QaDecision(
        RewriteResult rewrite,
        boolean highRisk,
        List<RetrievedChunk> chunks,
        ConfidenceResult confidence,
        boolean answerAllowed,
        String fallbackAnswer,
        String riskTip) {

    public QaDecision {
        chunks = chunks == null ? List.of() : List.copyOf(chunks);
    }
}
