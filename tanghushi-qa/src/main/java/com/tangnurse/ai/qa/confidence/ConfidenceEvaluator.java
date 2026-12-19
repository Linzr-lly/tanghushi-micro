package com.tangnurse.ai.qa.confidence;

import com.tangnurse.ai.qa.config.QaProperties;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 置信度评估：词法覆盖率 50% + 语义分 25% + 召回均值 25%，低于阈值触发兜底回复。
 * 纯函数实现，不依赖外部资源，便于单测与热调参数。
 */
@Component
public class ConfidenceEvaluator {

    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fff]+");
    private static final Pattern ALNUM = Pattern.compile("[a-z0-9]+");

    private final QaProperties properties;

    public ConfidenceEvaluator(QaProperties properties) {
        this.properties = properties;
    }

    public ConfidenceResult evaluate(String query, List<String> keywords, List<RetrievedChunk> chunks) {
        QaProperties.Confidence cfg = properties.getConfidence();
        if (chunks == null || chunks.isEmpty()) {
            return new ConfidenceResult(0.0, 0.0, 0.0, 0.0, false, true);
        }

        Set<String> terms = extractTerms(query, keywords);
        double lexical = round(lexicalCoverage(terms, chunks));
        double semantic = round(clamp(maxEffectiveScore(chunks)));
        double mean = round(clamp(meanEffectiveScore(chunks)));
        double score = round(clamp(cfg.getLexicalWeight() * lexical
                + cfg.getSemanticWeight() * semantic
                + cfg.getMeanWeight() * mean));

        boolean strong = semantic >= cfg.getStrongGroundingThreshold()
                && lexical >= cfg.getStrongGroundingLexicalCoverage();
        boolean fallback = !strong && score < cfg.getThreshold();

        return new ConfidenceResult(score, lexical, semantic, mean, strong, fallback);
    }

    /** 关键词整词 + 问句汉字 bigram/字母数字段，混合构成词法口径 */
    static Set<String> extractTerms(String query, List<String> keywords) {
        Set<String> terms = new LinkedHashSet<>();
        if (keywords != null) {
            for (String keyword : keywords) {
                String normalized = normalize(keyword);
                if (!normalized.isEmpty()) {
                    terms.add(normalized);
                }
            }
        }
        if (query != null) {
            String normalized = normalize(query);
            Matcher han = HAN.matcher(normalized);
            while (han.find()) {
                String segment = han.group();
                if (segment.length() == 1) {
                    terms.add(segment);
                    continue;
                }
                for (int i = 0; i + 2 <= segment.length(); i++) {
                    terms.add(segment.substring(i, i + 2));
                }
            }
            Matcher alnum = ALNUM.matcher(normalized);
            while (alnum.find()) {
                terms.add(alnum.group());
            }
        }
        return terms;
    }

    private static double lexicalCoverage(Set<String> terms, List<RetrievedChunk> chunks) {
        if (terms.isEmpty()) {
            return 0.0;
        }
        StringBuilder pool = new StringBuilder();
        for (RetrievedChunk chunk : chunks) {
            if (chunk.content() != null) {
                pool.append(normalize(chunk.content())).append(' ');
            }
        }
        String content = pool.toString();
        int hit = 0;
        for (String term : terms) {
            if (content.contains(term)) {
                hit++;
            }
        }
        return hit / (double) terms.size();
    }

    private static double maxEffectiveScore(List<RetrievedChunk> chunks) {
        double max = 0.0;
        for (RetrievedChunk chunk : chunks) {
            max = Math.max(max, effectiveScore(chunk));
        }
        return max;
    }

    private static double meanEffectiveScore(List<RetrievedChunk> chunks) {
        double sum = 0.0;
        for (RetrievedChunk chunk : chunks) {
            sum += effectiveScore(chunk);
        }
        return sum / chunks.size();
    }

    /** 有精排分用精排分，否则用向量相似度分 */
    private static double effectiveScore(RetrievedChunk chunk) {
        return chunk.rerankScore() != null ? chunk.rerankScore() : chunk.semanticScore();
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        String lower = text.toLowerCase();
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if (Character.isLetterOrDigit(ch) || Character.isWhitespace(ch)) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }

    private static double clamp(double value) {
        if (Double.isNaN(value) || value < 0.0) {
            return 0.0;
        }
        return Math.min(value, 1.0);
    }

    private static double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }
}
