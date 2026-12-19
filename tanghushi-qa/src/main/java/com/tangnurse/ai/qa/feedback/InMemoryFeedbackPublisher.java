package com.tangnurse.ai.qa.feedback;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class InMemoryFeedbackPublisher implements FeedbackPublisher {

    private final List<FeedbackEvent> events = new CopyOnWriteArrayList<>();
    private final AtomicInteger up = new AtomicInteger();
    private final AtomicInteger down = new AtomicInteger();

    @Override
    public void publish(FeedbackEvent event) {
        events.add(event);
        if (event.score() > 0) {
            up.incrementAndGet();
        } else if (event.score() < 0) {
            down.incrementAndGet();
        }
    }

    public List<FeedbackEvent> events() {
        return List.copyOf(events);
    }

    public int upCount() {
        return up.get();
    }

    public int downCount() {
        return down.get();
    }
}
