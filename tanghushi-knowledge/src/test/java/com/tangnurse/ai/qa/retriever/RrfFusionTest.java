package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RrfFusionTest {

    private static RetrievedChunk chunk(long id) {
        return RetrievedChunk.of(id, id, "content-" + id, 0.5);
    }

    @Test
    void mergesTwoRankingsWithRrf() {
        List<RetrievedChunk> listA = List.of(chunk(1), chunk(2));
        List<RetrievedChunk> listB = List.of(chunk(2), chunk(3));

        List<RetrievedChunk> fused = RrfFusion.fuse(List.of(listA, listB), 60);

        assertThat(fused).extracting(RetrievedChunk::chunkId).containsExactly(2L, 1L, 3L);
    }

    @Test
    void emptyInputReturnsEmpty() {
        assertThat(RrfFusion.fuse(List.of(), 60)).isEmpty();
        assertThat(RrfFusion.fuse(List.of(List.of()), 60)).isEmpty();
    }
}
