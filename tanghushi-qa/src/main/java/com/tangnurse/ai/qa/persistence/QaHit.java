package com.tangnurse.ai.qa.persistence;

import java.math.BigDecimal;

public record QaHit(
        long id,
        long messageId,
        long docId,
        Long chunkId,
        Integer chunkNo,
        String chapter,
        Integer contentType,
        BigDecimal hitScore) {
}
