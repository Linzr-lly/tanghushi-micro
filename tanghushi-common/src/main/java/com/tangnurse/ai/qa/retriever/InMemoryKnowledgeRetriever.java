package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.rerank.RerankClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地演示检索：知识片段来自 data/knowledge_base.json。
 * 两条路：关键词覆盖率（路 A）+ 字符 bigram 余弦（路 B），RRF 融合后取 topK。
 * 路 B 仅作离线代理，生产环境由 ES 的向量 + 关键词混合召回替代。
 */
public class InMemoryKnowledgeRetriever implements KnowledgeRetriever {

    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fff]+");
    private static final Pattern ALNUM = Pattern.compile("[a-z0-9]+");
    private static final double MIN_SCORE = 0.10;

    public record KnowledgeChunk(long docId, int chunkNo, String title, String chapter, int contentType, String content) {
        public long chunkId() {
            return docId * 1000L + chunkNo;
        }
    }

    private final List<KnowledgeChunk> chunks;
    private final RerankClient rerankClient;
    private final int topK;
    private final int rrfK;

    public InMemoryKnowledgeRetriever(List<KnowledgeChunk> chunks, RerankClient rerankClient, int topK, int rrfK) {
        this.chunks = List.copyOf(chunks);
        this.rerankClient = rerankClient;
        this.topK = Math.max(1, topK);
        this.rrfK = Math.max(1, rrfK);
    }

    @Override
    public List<RetrievedChunk> retrieve(String original, String rewritten, List<String> keywords) {
        String rewrittenText = (rewritten == null || rewritten.isBlank()) ? original : rewritten;
        if (rewrittenText == null || rewrittenText.isBlank()) {
            return List.of();
        }
        String queryAll = original == null || original.isBlank() ? rewrittenText : rewrittenText + " " + original;
        Set<String> queryTerms = terms(keywords, rewrittenText, original);

        Map<Long, Double> lexicalMap = new HashMap<>();
        Map<Long, Double> cosineMap = new HashMap<>();
        List<RetrievedChunk> byLexical = new ArrayList<>();
        List<RetrievedChunk> bySemantic = new ArrayList<>();
        Map<String, Integer> queryGrams = gramCounts(compact(queryAll));

        for (KnowledgeChunk chunk : chunks) {
            String haystack = compact(chunk.title() + " " + chunk.content());
            double coverage = coverage(queryTerms, haystack);
            double cosine = cosine(queryGrams, gramCounts(haystack));
            lexicalMap.put(chunk.chunkId(), coverage);
            cosineMap.put(chunk.chunkId(), cosine);
            RetrievedChunk base = new RetrievedChunk(chunk.chunkId(), chunk.docId(), chunk.chunkNo(),
                    chunk.chapter(), chunk.contentType(), chunk.content(), coverage, null);
            if (coverage > 0) {
                byLexical.add(base);
            }
            if (cosine > 0) {
                bySemantic.add(base);
            }
        }
        byLexical.sort((a, b) -> Double.compare(b.semanticScore(), a.semanticScore()));
        bySemantic.sort((a, b) -> Double.compare(cosineMap.get(b.chunkId()), cosineMap.get(a.chunkId())));

        List<RetrievedChunk> fused = RrfFusion.fuse(List.of(byLexical, bySemantic), rrfK);
        List<RetrievedChunk> result = new ArrayList<>();
        for (RetrievedChunk candidate : fused) {
            double lexical = lexicalMap.getOrDefault(candidate.chunkId(), 0.0);
            double cosine = cosineMap.getOrDefault(candidate.chunkId(), 0.0);
            double combined = round(Math.min(1.0, 0.55 * lexical + 0.45 * cosine));
            if (combined < MIN_SCORE) {
                continue;
            }
            result.add(new RetrievedChunk(candidate.chunkId(), candidate.docId(), candidate.chunkNo(),
                    candidate.chapter(), candidate.contentType(), candidate.content(), combined, null));
            if (result.size() >= topK) {
                break;
            }
        }
        if (rerankClient != null && !result.isEmpty()) {
            return rerankClient.rerank(rewrittenText, result, topK);
        }
        return result;
    }

    private static double coverage(Set<String> terms, String haystack) {
        if (terms.isEmpty()) {
            return 0.0;
        }
        int hit = 0;
        for (String term : terms) {
            if (haystack.contains(term)) {
                hit++;
            }
        }
        return hit / (double) terms.size();
    }

    static Set<String> terms(List<String> keywords, String... texts) {
        Set<String> terms = new LinkedHashSet<>();
        if (keywords != null) {
            for (String keyword : keywords) {
                String normalized = normalize(keyword);
                if (!normalized.isEmpty()) {
                    terms.add(normalized);
                }
            }
        }
        for (String text : texts) {
            String normalized = normalize(text);
            if (normalized.isEmpty()) {
                continue;
            }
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

    private static Map<String, Integer> gramCounts(String compact) {
        Map<String, Integer> counts = new HashMap<>();
        if (compact.length() == 1) {
            counts.merge(compact, 1, Integer::sum);
            return counts;
        }
        for (int i = 0; i + 2 <= compact.length(); i++) {
            counts.merge(compact.substring(i, i + 2), 1, Integer::sum);
        }
        return counts;
    }

    private static double cosine(Map<String, Integer> a, Map<String, Integer> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        double dot = 0.0;
        for (Map.Entry<String, Integer> entry : a.entrySet()) {
            Integer other = b.get(entry.getKey());
            if (other != null) {
                dot += (double) entry.getValue() * other;
            }
        }
        if (dot == 0.0) {
            return 0.0;
        }
        double normA = 0.0;
        for (Integer value : a.values()) {
            normA += (double) value * value;
        }
        double normB = 0.0;
        for (Integer value : b.values()) {
            normB += (double) value * value;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private static String compact(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                sb.append(Character.toLowerCase(ch));
            }
        }
        return sb.toString();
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

    private static double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }
}
