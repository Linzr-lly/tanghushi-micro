package com.tangnurse.ai.qa.llm;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 基于 Spring AI Alibaba（DashScope）的模型调用实现，模型由 spring.ai.dashscope.chat.model 指定（qwen-plus）。
 * ChatModel 不存在时仍可启动，调用方按异常降级（改写回退原问题、回答回退抽取式）。
 */
@Component
public class DashScopeLlmClient implements LlmClient {

    private final ChatClient chatClient;

    public DashScopeLlmClient(ObjectProvider<ChatModel> chatModelProvider) {
        ChatModel chatModel = chatModelProvider.getIfAvailable();
        this.chatClient = chatModel == null ? null : ChatClient.create(chatModel);
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        if (chatClient == null) {
            throw new IllegalStateException("ChatModel 不可用（请检查 spring.ai.dashscope.api-key）");
        }
        return chatClient.prompt()
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();
    }
}
