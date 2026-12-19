package com.tangnurse.ai.qa.embedding;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HashingEmbeddingClientTest {

    @Test
    void producesNormalizedDeterministicVector() {
        HashingEmbeddingClient client = new HashingEmbeddingClient(1024);
        float[] a = client.embed("早上血糖高能吃粥吗");
        float[] b = client.embed("早上血糖高能吃粥吗");
        assertEquals(1024, a.length);
        assertArrayEquals(a, b);
        double norm = 0.0;
        for (float v : a) {
            norm += (double) v * v;
        }
        assertEquals(1.0, Math.sqrt(norm), 1e-5);
        assertEquals(1024, client.dimension());
    }

    @Test
    void similarTextsAreCloserThanUnrelatedOnes() {
        HashingEmbeddingClient client = new HashingEmbeddingClient(1024);
        float[] base = client.embed("早上血糖高能吃粥吗");
        float[] similar = client.embed("早上血糖高能吃粥吗，粥的升糖指数");
        float[] unrelated = client.embed("采购清单与厨房库存联动");
        assertTrue(cosine(base, similar) > cosine(base, unrelated));
        assertFalse(Arrays.equals(base, unrelated));
    }

    @Test
    void blankTextReturnsNullAndBatchKeepsOrder() {
        HashingEmbeddingClient client = new HashingEmbeddingClient(16);
        assertNull(client.embed("  "));
        var batch = client.embedBatch(java.util.List.of("血糖", "低 GI 主食", "  "));
        assertEquals(3, batch.size());
        assertEquals(16, batch.get(0).length);
        assertNull(batch.get(2));
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
        }
        return dot;
    }
}
