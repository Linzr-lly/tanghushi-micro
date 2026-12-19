package com.tangnurse.ai.qa.rewrite;

import com.tangnurse.ai.qa.config.QaProperties;
import com.tangnurse.ai.qa.llm.LlmClient;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

import static org.assertj.core.api.Assertions.assertThat;

class QwenQueryRewriterTest {

    private static final Executor DIRECT = Runnable::run;

    private static QaProperties defaults() {
        return new QaProperties();
    }

    @Test
    void parsesValidJson() {
        LlmClient llm = (system, user) ->
                "{\"rewritten\":\"糖尿病患者早餐能否喝粥\",\"keywords\":[\"糖尿病\",\"早餐\",\"粥\"]}";
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, defaults(), DIRECT);

        RewriteResult result = rewriter.rewrite("早上血糖高能吃粥吗");

        assertThat(result.degraded()).isFalse();
        assertThat(result.original()).isEqualTo("早上血糖高能吃粥吗");
        assertThat(result.rewritten()).isEqualTo("糖尿病患者早餐能否喝粥");
        assertThat(result.keywords()).containsExactly("糖尿病", "早餐", "粥");
        assertThat(result.degradeReason()).isNull();
    }

    @Test
    void stripsMarkdownFence() {
        LlmClient llm = (system, user) ->
                "```json\n{\"rewritten\":\"高血糖 早餐 饮食\",\"keywords\":[\"高血糖\"]}\n```";
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, defaults(), DIRECT);

        RewriteResult result = rewriter.rewrite("血糖高吃什么");

        assertThat(result.degraded()).isFalse();
        assertThat(result.rewritten()).isEqualTo("高血糖 早餐 饮食");
        assertThat(result.keywords()).containsExactly("高血糖");
    }

    @Test
    void fallsBackWhenLlmThrows() {
        LlmClient llm = (system, user) -> {
            throw new IllegalStateException("dashscope 503");
        };
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, defaults(), DIRECT);

        RewriteResult result = rewriter.rewrite("早上血糖高能吃粥吗");

        assertThat(result.degraded()).isTrue();
        assertThat(result.degradeReason()).isEqualTo("llm-error");
        assertThat(result.rewritten()).isEqualTo("早上血糖高能吃粥吗");
        assertThat(result.keywords()).isEmpty();
    }

    @Test
    void fallsBackOnInvalidJson() {
        LlmClient llm = (system, user) -> "这个问题我不太确定，建议咨询医生。";
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, defaults(), DIRECT);

        RewriteResult result = rewriter.rewrite("早上血糖高能吃粥吗");

        assertThat(result.degraded()).isTrue();
        assertThat(result.degradeReason()).isEqualTo("not-json");
        assertThat(result.rewritten()).isEqualTo("早上血糖高能吃粥吗");
    }

    @Test
    void fallsBackWhenRewrittenMissing() {
        LlmClient llm = (system, user) -> "{\"keywords\":[\"血糖\"]}";
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, defaults(), DIRECT);

        RewriteResult result = rewriter.rewrite("早上血糖高能吃粥吗");

        assertThat(result.degraded()).isTrue();
        assertThat(result.degradeReason()).isEqualTo("missing-rewritten");
    }

    @Test
    void fallsBackOnTimeout() {
        QaProperties props = defaults();
        props.getRewrite().setTimeoutMs(50L);
        LlmClient llm = (system, user) -> {
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "{\"rewritten\":\"迟到\",\"keywords\":[]}";
        };
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, props, ForkJoinPool.commonPool());

        RewriteResult result = rewriter.rewrite("早上血糖高能吃粥吗");

        assertThat(result.degraded()).isTrue();
        assertThat(result.degradeReason()).isEqualTo("timeout");
        assertThat(result.rewritten()).isEqualTo("早上血糖高能吃粥吗");
    }

    @Test
    void blankQuestionDegradesWithoutCallingLlm() {
        LlmClient llm = (system, user) -> {
            throw new AssertionError("空问题不应调用模型");
        };
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, defaults(), DIRECT);

        RewriteResult result = rewriter.rewrite("   ");

        assertThat(result.degraded()).isTrue();
        assertThat(result.degradeReason()).isEqualTo("blank");
        assertThat(result.rewritten()).isBlank();
    }

    @Test
    void disabledSkipsLlm() {
        QaProperties props = defaults();
        props.getRewrite().setEnabled(false);
        LlmClient llm = (system, user) -> {
            throw new AssertionError("关闭改写时不应调用模型");
        };
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, props, DIRECT);

        RewriteResult result = rewriter.rewrite("早上血糖高能吃粥吗");

        assertThat(result.degraded()).isTrue();
        assertThat(result.degradeReason()).isEqualTo("disabled");
    }

    @Test
    void capsKeywordsAtConfiguredMaximum() {
        QaProperties props = defaults();
        props.getRewrite().setMaxKeywords(3);
        LlmClient llm = (system, user) ->
                "{\"rewritten\":\"规范问题\",\"keywords\":[\"一\",\"二\",\"三\",\"四\",\"五\",\"一\"]}";
        QwenQueryRewriter rewriter = new QwenQueryRewriter(llm, props, DIRECT);

        RewriteResult result = rewriter.rewrite("原问题");

        assertThat(result.keywords()).containsExactly("一", "二", "三");
    }
}
