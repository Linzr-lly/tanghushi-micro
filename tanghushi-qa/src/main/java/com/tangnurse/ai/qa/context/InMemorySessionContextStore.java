package com.tangnurse.ai.qa.context;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内会话上下文：等价 Redis qa:ctx:{sessionId}（String JSON，TTL 30 分钟）。
 */
public class InMemorySessionContextStore implements SessionContextStore {

    private static final int MAX_STORED_TURNS = 20;

    private final long ttlMillis;
    private final Map<Long, Entry> store = new ConcurrentHashMap<>();

    public InMemorySessionContextStore(Duration ttl) {
        this.ttlMillis = ttl.toMillis();
    }

    @Override
    public List<Turn> load(long sessionId, int maxTurns) {
        Entry entry = store.get(sessionId);
        if (entry == null) {
            return List.of();
        }
        if (System.currentTimeMillis() > entry.expireAt) {
            store.remove(sessionId, entry);
            return List.of();
        }
        List<Turn> all = new ArrayList<>(entry.turns);
        int keep = Math.max(0, maxTurns);
        int from = Math.max(0, all.size() - keep);
        return List.copyOf(all.subList(from, all.size()));
    }

    @Override
    public void append(long sessionId, String question, String answer) {
        long now = System.currentTimeMillis();
        store.compute(sessionId, (key, old) -> {
            Deque<Turn> turns = (old == null || now > old.expireAt) ? new ArrayDeque<>() : old.turns;
            turns.addLast(new Turn(question, answer));
            while (turns.size() > MAX_STORED_TURNS) {
                turns.removeFirst();
            }
            return new Entry(turns, now + ttlMillis);
        });
    }

    private static final class Entry {
        private final Deque<Turn> turns;
        private final long expireAt;

        private Entry(Deque<Turn> turns, long expireAt) {
            this.turns = turns;
            this.expireAt = expireAt;
        }
    }
}
