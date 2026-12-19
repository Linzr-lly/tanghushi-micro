package com.tangnurse.ai.qa.dto;

import java.util.List;

/**
 * qa-service → knowledge-service 的检索契约请求。
 * 与 KnowledgeRetriever.retrieve(originalQuestion, rewrittenQuestion, keywords) 入参一一对应。
 */
public record RetrieveRequest(
        String originalQuestion,
        String rewrittenQuestion,
        List<String> keywords,
        int topK) {

    public RetrieveRequest {
        if (keywords == null) {
            keywords = List.of();
        }
        if (topK <= 0) {
            topK = 8;
        }
    }
}
