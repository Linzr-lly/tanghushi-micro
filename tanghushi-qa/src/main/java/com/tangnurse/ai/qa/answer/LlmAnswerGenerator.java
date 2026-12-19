package com.tangnurse.ai.qa.answer;

import com.tangnurse.ai.qa.context.Turn;
import com.tangnurse.ai.qa.llm.LlmClient;
import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基于 qwen-plus 的回答生成：把召回片段编号注入 Prompt，解析 [n] 引用标注。
 * 调用失败由 RoutingAnswerGenerator 统一降级为抽取式。
 */
public class LlmAnswerGenerator implements AnswerGenerator {

    private static final Pattern CITE = Pattern.compile("\\[(\\d{1,2})]");

    private static final String BASE_SYSTEM = """
            你是糖护士 AI 慢病问答助手，面向糖尿病患者提供健康科普参考。
            必须仅依据【参考片段】作答：
            1. 只能使用参考片段中出现的信息，不得编造；
            2. 每个结论后面用 [编号] 标注所依据的片段，编号必须来自参考片段列表；
            3. 参考片段不足以回答时，直接说明"知识库暂未找到足够的依据"，并建议咨询医生；
            4. 不要给出具体的用药剂量，不要让用户自行调整用药。
            """;

    private static final String HIGH_RISK_SUFFIX =
            "\n本问题涉及用药或急症风险，只做科普解释和就医建议，不给出具体操作结论，并明确提示用户立即就医或咨询医生。";

    private final LlmClient llmClient;

    public LlmAnswerGenerator(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    @Override
    public GeneratedAnswer generate(AnswerRequest request) {
        String system = request.highRisk() ? BASE_SYSTEM + HIGH_RISK_SUFFIX : BASE_SYSTEM;
        String raw = llmClient.complete(system, buildUser(request));
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException("LLM 返回为空");
        }
        String content = raw.trim();
        return new GeneratedAnswer(content, extractCitations(content, request.chunks()), false, "llm");
    }

    private List<Long> extractCitations(String content, List<RetrievedChunk> chunks) {
        Set<Integer> indexes = new LinkedHashSet<>();
        Matcher matcher = CITE.matcher(content);
        while (matcher.find()) {
            indexes.add(Integer.parseInt(matcher.group(1)));
        }
        List<Long> ids = new ArrayList<>();
        for (Integer idx : indexes) {
            if (idx >= 1 && idx <= chunks.size()) {
                ids.add(chunks.get(idx - 1).chunkId());
            }
        }
        return ids;
    }

    private String buildUser(AnswerRequest request) {
        StringBuilder sb = new StringBuilder("【参考片段】\n");
        int i = 1;
        for (RetrievedChunk chunk : request.chunks()) {
            sb.append('[').append(i).append("] ");
            if (chunk.chapter() != null && !chunk.chapter().isBlank()) {
                sb.append('（').append(chunk.chapter()).append("）");
            }
            sb.append(chunk.content()).append('\n');
            i++;
        }
        if (!request.history().isEmpty()) {
            sb.append("\n【最近对话】\n");
            for (Turn turn : request.history()) {
                sb.append("用户：").append(turn.question()).append('\n');
                sb.append("助手：").append(turn.answer()).append('\n');
            }
        }
        sb.append("\n【用户问题】\n").append(request.question());
        return sb.toString();
    }
}
