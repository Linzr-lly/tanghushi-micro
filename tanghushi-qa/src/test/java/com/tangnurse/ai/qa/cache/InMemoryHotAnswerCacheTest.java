package com.tangnurse.ai.qa.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryHotAnswerCacheTest {

    @Test
    void cachesOnlyAfterThreshold() {
        InMemoryHotAnswerCache cache = new InMemoryHotAnswerCache(2, Duration.ofMinutes(5));
        CachedAnswer answer = new CachedAnswer("answer", List.of(), true, 0.5);

        cache.record("k", answer);
        assertThat(cache.get("k")).isEmpty();

        cache.record("k", answer);
        assertThat(cache.get("k")).isPresent();
        assertThat(cache.frequency("k")).isEqualTo(2);
    }

    @Test
    void unknownKeyReturnsEmpty() {
        InMemoryHotAnswerCache cache = new InMemoryHotAnswerCache(2, Duration.ofMinutes(5));

        assertThat(cache.get("missing")).isEmpty();
    }
}
