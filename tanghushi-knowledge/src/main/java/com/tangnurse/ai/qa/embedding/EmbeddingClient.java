package com.tangnurse.ai.qa.embedding;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本向量化入口。ES kNN 路的 query_vector 与索引灌库时的 emb 字段都由它产出。
 * embed 返回 null 表示当前不可用（调用方应降级为纯关键词检索）。
 */
public interface EmbeddingClient {

    float[] embed(String text);

    /** 向量维度，用于校验与 mapping 的 dims 是否一致；0 表示未知 */
    default int dimension() {
        return 0;
    }

    default List<float[]> embedBatch(List<String> texts) {
        List<float[]> out = new ArrayList<>();
        if (texts == null) {
            return out;
        }
        for (String text : texts) {
            out.add(embed(text));
        }
        return out;
    }
}
