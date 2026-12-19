package com.tangnurse.ai.qa.answer;

import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * 抽取式回答：不调用大模型，直接摘录高相关召回片段并附引用编号。
 * 只保留与 Top1 分差在一定范围内的片段，避免把低分弱相关片段拼进答案。
 * 用于本地演示或模型不可用时的降级。
 */
public class ExtractiveAnswerGenerator implements AnswerGenerator {

    private static final int MAX_CHUNKS = 3;
    private static final double MIN_ABSOLUTE_SCORE = 0.25;
    private static final double RELATIVE_FLOOR = 0.55;

    @Override
    public GeneratedAnswer generate(AnswerRequest request) {
        List<RetrievedChunk> chunks = request.chunks();
        if (chunks == null || chunks.isEmpty()) {
            return new GeneratedAnswer(
                    "知识库中暂未找到足够的资料回答这个问题。建议咨询医生或专业医护人员。",
                    List.of(), true, "extractive");
        }
        double topScore = effectiveScore(chunks.get(0));
        double floor = Math.max(MIN_ABSOLUTE_SCORE, topScore * RELATIVE_FLOOR);
        List<RetrievedChunk> selected = new ArrayList<>();
        for (RetrievedChunk chunk : chunks) {
            if (selected.size() >= MAX_CHUNKS) {
                break;
            }
            if (selected.isEmpty() || effectiveScore(chunk) >= floor) {
                selected.add(chunk);
            }
        }

        StringBuilder sb = new StringBuilder("根据慢病知识库资料，为你整理如下参考：\n");
        List<Long> cited = new ArrayList<>(selected.size());
        for (int i = 0; i < selected.size(); i++) {
            RetrievedChunk chunk = selected.get(i);
            sb.append(i + 1).append(". ").append(chunk.content() == null ? "" : chunk.content().trim())
                    .append(" [").append(i + 1).append("]\n");
            cited.add(chunk.chunkId());
        }
        if (request.highRisk()) {
            sb.append("提示：以上为科普参考，涉及用药或急症判断，请立即咨询医生或前往正规医疗机构。");
        }
        return new GeneratedAnswer(sb.toString().trim(), cited, true, "extractive");
    }

    private static double effectiveScore(RetrievedChunk chunk) {
        return chunk.rerankScore() != null ? chunk.rerankScore() : chunk.semanticScore();
    }
}
