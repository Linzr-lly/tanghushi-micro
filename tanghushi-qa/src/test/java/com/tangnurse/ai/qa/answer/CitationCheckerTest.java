package com.tangnurse.ai.qa.answer;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CitationCheckerTest {

    private final List<RetrievedChunk> chunks = List.of(
            RetrievedChunk.of(101, 1, "A", 0.9),
            RetrievedChunk.of(102, 1, "B", 0.7),
            RetrievedChunk.of(103, 1, "C", 0.5));

    @Test
    void keepsOnlyCitedChunksInRecallOrder() {
        List<RetrievedChunk> valid = CitationChecker.restrict(List.of(103L, 999L, 101L), chunks);

        assertThat(valid).extracting(RetrievedChunk::chunkId).containsExactly(101L, 103L);
    }

    @Test
    void emptyOrNullCitationsReturnEmpty() {
        assertThat(CitationChecker.restrict(List.of(), chunks)).isEmpty();
        assertThat(CitationChecker.restrict(null, chunks)).isEmpty();
        assertThat(CitationChecker.restrict(List.of(101L), null)).isEmpty();
    }

    @Test
    void citationsOutsideRecallSetAreDropped() {
        assertThat(CitationChecker.restrict(List.of(999L, 1000L), chunks)).isEmpty();
    }
}
