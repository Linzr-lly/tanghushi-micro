package com.tangnurse.ai.qa.cache;

import com.tangnurse.ai.qa.model.CiteItem;

import java.util.List;

/** 高频问题缓存条目（对应 Redis qa:hot:{questionHash}） */
public record CachedAnswer(String answer, List<CiteItem> cites, boolean degraded, double confidenceScore) {

    public CachedAnswer {
        cites = cites == null ? List.of() : List.copyOf(cites);
    }
}
