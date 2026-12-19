package com.tangnurse.ai.qa.cache;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 进程内高频问答缓存：同一规范化问题提问 >= freqThreshold 次后写入，TTL 默认 120 分钟。
 */
public class InMemoryHotAnswerCache implements HotAnswerCache {

    private final int freqThreshold;
    private final long ttlMillis;
    private final Map<String, Holder> store = new ConcurrentHashMap<>();

    public InMemoryHotAnswerCache(int freqThreshold, Duration ttl) {
        this.freqThreshold = Math.max(1, freqThreshold);
        this.ttlMillis = ttl.toMillis();
    }

    @Override
    public Optional<CachedAnswer> get(String cacheKey) {
        Holder holder = store.get(cacheKey);
        if (holder == null || holder.answer == null || System.currentTimeMillis() > holder.expireAt) {
            return Optional.empty();
        }
        return Optional.of(holder.answer);
    }

    @Override
    public void record(String cacheKey, CachedAnswer answer) {
        Holder holder = store.computeIfAbsent(cacheKey, key -> new Holder());
        int count = holder.count.incrementAndGet();
        if (count >= freqThreshold) {
            holder.answer = answer;
            holder.expireAt = System.currentTimeMillis() + ttlMillis;
        }
    }

    @Override
    public void clear() {
        store.clear();
    }

    public int frequency(String cacheKey) {
        Holder holder = store.get(cacheKey);
        return holder == null ? 0 : holder.count.get();
    }

    private static final class Holder {
        private final AtomicInteger count = new AtomicInteger();
        private volatile CachedAnswer answer;
        private volatile long expireAt;
    }
}
