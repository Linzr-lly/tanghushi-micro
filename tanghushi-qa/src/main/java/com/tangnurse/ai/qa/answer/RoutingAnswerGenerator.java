package com.tangnurse.ai.qa.answer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 回答生成路由：
 * mode=extractive 直接抽取；mode=llm 强制模型（失败仍降级保证可用性）；mode=auto 优先模型，异常降级抽取。
 */
public class RoutingAnswerGenerator implements AnswerGenerator {

    private static final Logger log = LoggerFactory.getLogger(RoutingAnswerGenerator.class);

    private final String mode;
    private final AnswerGenerator llmGenerator;
    private final AnswerGenerator extractiveGenerator;

    public RoutingAnswerGenerator(String mode, AnswerGenerator llmGenerator, AnswerGenerator extractiveGenerator) {
        this.mode = mode == null ? "auto" : mode;
        this.llmGenerator = llmGenerator;
        this.extractiveGenerator = extractiveGenerator;
    }

    @Override
    public GeneratedAnswer generate(AnswerRequest request) {
        if ("extractive".equalsIgnoreCase(mode) || llmGenerator == null) {
            return extractiveGenerator.generate(request);
        }
        try {
            return llmGenerator.generate(request);
        } catch (Exception e) {
            log.warn("大模型回答失败，降级为抽取式: {}", e.toString());
            return extractiveGenerator.generate(request);
        }
    }
}
