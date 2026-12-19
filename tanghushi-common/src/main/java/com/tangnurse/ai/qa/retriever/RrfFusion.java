package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RRF 融合：score = Σ 1/(k + rank)，k 默认 60。
 * 只负责重排顺序，文档关键分由调用方另行计算。
 */
public final class RrfFusion {

    private RrfFusion() {
    }

    public static List<RetrievedChunk> fuse(List<List<RetrievedChunk>> rankedLists, int k) {
        if (rankedLists == null || rankedLists.isEmpty()) {
            return List.of();
        }
        int kk = Math.max(1, k);
        Map<Long, Double> scores = new LinkedHashMap<>();
        Map<Long, RetrievedChunk> refs = new LinkedHashMap<>();
        for (List<RetrievedChunk> list : rankedLists) {
            if (list == null) {
                continue;
            }
            for (int i = 0; i < list.size(); i++) {
                RetrievedChunk chunk = list.get(i);
                if (chunk == null) {
                    continue;
                }
                scores.merge(chunk.chunkId(), 1.0 / (kk + i + 1), Double::sum);
                refs.putIfAbsent(chunk.chunkId(), chunk);
            }
        }
        List<Map.Entry<Long, Double>> ordered = new ArrayList<>(scores.entrySet());
        ordered.sort((a, b) -> {
            int cmp = Double.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : Long.compare(a.getKey(), b.getKey());
        });
        List<RetrievedChunk> out = new ArrayList<>(ordered.size());
        for (Map.Entry<Long, Double> entry : ordered) {
            out.add(refs.get(entry.getKey()));
        }
        return out;
    }
}
