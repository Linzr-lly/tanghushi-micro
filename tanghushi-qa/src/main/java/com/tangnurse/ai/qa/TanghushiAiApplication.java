package com.tangnurse.ai.qa;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

import java.util.Arrays;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableDiscoveryClient
@EnableFeignClients
public class TanghushiAiApplication {

    public static void main(String[] args) {
        disableDashScopeChatWhenNoKey(args);
        SpringApplication.run(TanghushiAiApplication.class, args);
    }

    /** DashScope 各模型自动装配的开关属性（默认 dashscope，设为 none 则跳过） */
    private static final String[] MODEL_SWITCH_KEYS = {
            "spring.ai.model.chat",
            "spring.ai.model.embedding",
            "spring.ai.model.embedding.text",
            "spring.ai.model.embedding.multimodal",
            "spring.ai.model.image",
            "spring.ai.model.video",
            "spring.ai.model.audio.speech",
            "spring.ai.model.audio.transcription",
            "spring.ai.model.rerank"
    };

    /**
     * 未配置 DASHSCOPE_API_KEY 时关闭 DashScope 各模型自动装配，保证零依赖可启动；
     * 配置后自动启用 qwen-plus（改写与回答生成）。
     */
    private static void disableDashScopeChatWhenNoKey(String[] args) {
        if (System.getProperty("spring.ai.model.chat") != null) {
            return;
        }
        String envKey = System.getenv("DASHSCOPE_API_KEY");
        boolean keyProvided = (envKey != null && !envKey.isBlank())
                || (args != null && Arrays.stream(args).anyMatch(arg -> arg.contains("dashscope.api-key")));
        if (!keyProvided) {
            for (String key : MODEL_SWITCH_KEYS) {
                System.setProperty(key, "none");
            }
        }
    }
}
