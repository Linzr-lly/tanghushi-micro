package com.tangnurse.ai.qa.answer;

import com.tangnurse.ai.qa.context.Turn;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rewrite.RewriteResult;

import java.util.List;

public record AnswerRequest(
        String question,
        RewriteResult rewrite,
        List<RetrievedChunk> chunks,
        List<Turn> history,
        boolean highRisk) {

    public AnswerRequest {
        chunks = chunks == null ? List.of() : List.copyOf(chunks);
        history = history == null ? List.of() : List.copyOf(history);
    }
}
