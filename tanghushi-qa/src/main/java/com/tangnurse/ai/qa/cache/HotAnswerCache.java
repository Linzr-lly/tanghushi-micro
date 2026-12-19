package com.tangnurse.ai.qa.cache;

import java.util.Optional;

public interface HotAnswerCache {

    Optional<CachedAnswer> get(String cacheKey);

    /**
     * 记一次同问题命中。达到阈值后写入缓存。
     */
    void record(String cacheKey, CachedAnswer answer);

    /** 清空高频缓存（维护/测试用） */
    void clear();
}
