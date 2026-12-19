package com.tangnurse.ai.qa.answer;

import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 引用强约束：只承认本次召回集合里的引用，集合外的引用一律丢弃。
 */
public final class CitationChecker {

    private CitationChecker() {
    }

    public static List<RetrievedChunk> restrict(List<Long> citedChunkIds, List<RetrievedChunk> chunks) {
        if (chunks == null || chunks.isEmpty() || citedChunkIds == null || citedChunkIds.isEmpty()) {
            return List.of();
        }
        Set<Long> cited = new HashSet<>(citedChunkIds);
        List<RetrievedChunk> valid = new ArrayList<>();
        for (RetrievedChunk chunk : chunks) {
            if (cited.contains(chunk.chunkId())) {
                valid.add(chunk);
            }
        }
        return valid;
    }
}
