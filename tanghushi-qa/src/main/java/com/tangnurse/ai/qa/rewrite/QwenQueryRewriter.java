package com.tangnurse.ai.qa.rewrite;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.tangnurse.ai.qa.config.QaProperties;
import com.tangnurse.ai.qa.llm.LlmClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 基于 qwen-plus 的问句改写：口语转规范术语、补全指代、抽取检索关键词。
 * 任何异常（超时、模型报错、输出非法）均降级为原问题直出，不阻塞检索主链路。
 */
@Component
public class QwenQueryRewriter implements QueryRewriter {

    private static final String SYSTEM_PROMPT = """
            你是糖尿病健康问答系统的检索辅助模块，只负责改写问句，不回答用户的问题。
            请把用户的口语化问题改写为适合在慢病知识库中检索的规范查询：
            1. 补全省略的主语、指代对象与时间范围；
            2. 把口语说法转成规范的医学或营养学表述，例如"血糖高"改为"高血糖"，"指标高"改为"血糖升高"；
            3. 抽取不超过 %d 个与问题强相关的检索关键词。
            只输出一个 JSON 对象，不要输出解释文字，不要使用 Markdown 代码块：
            {"rewritten":"改写后的问题","keywords":["关键词1","关键词2"]}
            """;

    private final LlmClient llmClient;
    private final QaProperties properties;
    private final String apiKey;
    private final Executor executor;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public QwenQueryRewriter(LlmClient llmClient, QaProperties properties,
                             @Value("${spring.ai.dashscope.api-key:}") String apiKey) {
        this(llmClient, properties, apiKey, ForkJoinPool.commonPool());
    }

    QwenQueryRewriter(LlmClient llmClient, QaProperties properties, Executor executor) {
        this(llmClient, properties, "test-key", executor);
    }

    QwenQueryRewriter(LlmClient llmClient, QaProperties properties, String apiKey, Executor executor) {
        this.llmClient = llmClient;
        this.properties = properties;
        this.apiKey = apiKey;
        this.executor = executor;
    }

    @Override
    public RewriteResult rewrite(String question) {
        if (question == null || question.isBlank()) {
            return RewriteResult.identity(question, "blank");
        }
        QaProperties.Rewrite cfg = properties.getRewrite();
        if (!cfg.isEnabled()) {
            return RewriteResult.identity(question, "disabled");
        }
        if (apiKey == null || apiKey.isBlank()) {
            return RewriteResult.identity(question, "no-api-key");
        }
        int maxKeywords = Math.max(1, cfg.getMaxKeywords());
        CompletableFuture<String> future = CompletableFuture.supplyAsync(
                () -> llmClient.complete(SYSTEM_PROMPT.formatted(maxKeywords), question), executor);
        String raw;
        try {
            raw = future.get(cfg.getTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            return RewriteResult.identity(question, "timeout");
        } catch (ExecutionException e) {
            return RewriteResult.identity(question, "llm-error");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return RewriteResult.identity(question, "interrupted");
        } catch (RuntimeException e) {
            return RewriteResult.identity(question, "llm-error");
        }
        return parse(question, raw, maxKeywords);
    }

    private RewriteResult parse(String question, String raw, int maxKeywords) {
        if (raw == null || raw.isBlank()) {
            return RewriteResult.identity(question, "empty-response");
        }
        String json = extractJson(raw);
        if (json == null) {
            return RewriteResult.identity(question, "not-json");
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            String rewritten = root.path("rewritten").asText("").trim();
            if (rewritten.isEmpty()) {
                return RewriteResult.identity(question, "missing-rewritten");
            }
            return new RewriteResult(question, rewritten, readKeywords(root, maxKeywords), false, null);
        } catch (Exception e) {
            return RewriteResult.identity(question, "parse-error");
        }
    }

    private List<String> readKeywords(JsonNode root, int maxKeywords) {
        Set<String> dedup = new LinkedHashSet<>();
        JsonNode array = root.path("keywords");
        if (array.isArray()) {
            for (JsonNode item : array) {
                String keyword = item.asText("").trim();
                if (keyword.isEmpty() || keyword.length() > 32) {
                    continue;
                }
                dedup.add(keyword);
                if (dedup.size() >= maxKeywords) {
                    break;
                }
            }
        }
        return new ArrayList<>(dedup);
    }

    /** 兼容模型把 JSON 包在 ```json 代码块或前后加说明文字的情况 */
    private String extractJson(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return raw.substring(start, end + 1);
    }
}
