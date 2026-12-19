package com.tangnurse.ai.qa.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/v1/ai/qa/feedback
 * score: 1 点赞，-1 点踩，0 取消
 */
public record FeedbackRequest(
        @NotNull(message = "messageId 不能为空") Long messageId,
        @NotNull(message = "score 不能为空")
        @Min(value = -1, message = "score 只能是 -1、0、1")
        @Max(value = 1, message = "score 只能是 -1、0、1")
        Integer score,
        @Size(max = 500, message = "comment 不能超过 500 字") String comment) {
}
