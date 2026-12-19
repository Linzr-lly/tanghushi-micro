package com.tangnurse.ai.qa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/v1/ai/qa/ask
 */
public record AskRequest(
        Long sessionId,
        @NotBlank(message = "question 不能为空")
        @Size(max = 512, message = "question 不能超过 512 字")
        String question,
        Boolean withProfile,
        Boolean stream) {

    public boolean streamEnabled() {
        return Boolean.TRUE.equals(stream);
    }

    public boolean withProfileEnabled() {
        return Boolean.TRUE.equals(withProfile);
    }
}
