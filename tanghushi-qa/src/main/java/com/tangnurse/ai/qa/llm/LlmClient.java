package com.tangnurse.ai.qa.llm;

/**
 * 对话模型调用最小抽象，便于替换模型与单测降级路径。
 */
public interface LlmClient {

    String complete(String systemPrompt, String userPrompt);
}
