package com.tangnurse.ai.qa.embedding;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 离线可复现的哈希向量（中文 bigram + 英文数字词 → 带符号哈希投影 → L2 归一化）。
 * 用于未配置 DASHSCOPE_API_KEY 时把 ES kNN 链路完整跑通，仅保证词面相似可召回，
 * 不具备真实语义泛化能力，生产必须切换 dashscope 模式重新灌库。
 */
public class HashingEmbeddingClient implements EmbeddingClient {

    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fff]+");
    private static final Pattern ALNUM = Pattern.compile("[a-z0-9]+");

    private final int dimension;

    public HashingEmbeddingClient(int dimension) {
        this.dimension = Math.max(1, dimension);
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public float[] embed(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String lower = text.toLowerCase();
        float[] vector = new float[dimension];
        Matcher han = HAN.matcher(lower);
        while (han.find()) {
            String segment = han.group();
            if (segment.length() == 1) {
                add(vector, segment, 1.0f);
            } else {
                for (int i = 0; i + 2 <= segment.length(); i++) {
                    add(vector, segment.substring(i, i + 2), 1.0f);
                }
            }
        }
        Matcher alnum = ALNUM.matcher(lower);
        while (alnum.find()) {
            add(vector, alnum.group(), 1.0f);
        }
        double norm = 0.0;
        for (float v : vector) {
            norm += (double) v * v;
        }
        if (norm == 0.0) {
            return null;
        }
        float inv = (float) (1.0 / Math.sqrt(norm));
        for (int i = 0; i < dimension; i++) {
            vector[i] *= inv;
        }
        return vector;
    }

    private void add(float[] vector, String feature, float weight) {
        int hash = mix(feature.hashCode());
        int index = Math.floorMod(hash, dimension);
        float sign = (hash >>> 31) == 0 ? 1.0f : -1.0f;
        vector[index] += sign * weight;
    }

    private static int mix(int hash) {
        int h = hash ^ (hash >>> 16);
        h *= 0x7feb352d;
        h ^= h >>> 15;
        h *= 0x846ca68b;
        return h ^ (h >>> 16);
    }

    /** 供灌库使用：与 embed 同一套特征，避免查询/索引向量不同源 */
    public static float[] of(String text, int dimension) {
        return new HashingEmbeddingClient(dimension).embed(text);
    }

    /** 便于诊断：查看特征命中分布（不影响主链路） */
    public static Map<String, Integer> featureCounts(String text) {
        Map<String, Integer> counts = new java.util.HashMap<>();
        if (text == null) {
            return counts;
        }
        String lower = text.toLowerCase();
        Matcher han = HAN.matcher(lower);
        while (han.find()) {
            String segment = han.group();
            if (segment.length() == 1) {
                counts.merge(segment, 1, Integer::sum);
            } else {
                for (int i = 0; i + 2 <= segment.length(); i++) {
                    counts.merge(segment.substring(i, i + 2), 1, Integer::sum);
                }
            }
        }
        Matcher alnum = ALNUM.matcher(lower);
        while (alnum.find()) {
            counts.merge(alnum.group(), 1, Integer::sum);
        }
        return counts;
    }
}
