package com.tangnurse.ai.qa.rerank;

import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.List;

/** 未启用精排时直接截断原排序 */
public class NoopRerankClient implements RerankClient {

    @Override
    public List<RetrievedChunk> rerank(String query, List<RetrievedChunk> chunks, int topN) {
        if (chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        int n = Math.min(Math.max(1, topN), chunks.size());
        return List.copyOf(chunks.subList(0, n));
    }
}
