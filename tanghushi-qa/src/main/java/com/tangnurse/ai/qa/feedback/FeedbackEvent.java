package com.tangnurse.ai.qa.feedback;

/** 回答反馈事件：score 1 点赞，-1 点踩，0 取消 */
public record FeedbackEvent(long messageId, long userId, int score, String comment, long timestamp) {
}
