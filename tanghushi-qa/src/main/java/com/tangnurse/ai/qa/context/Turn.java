package com.tangnurse.ai.qa.context;

/** 一轮问答（用于对话上下文） */
public record Turn(String question, String answer) {
}
