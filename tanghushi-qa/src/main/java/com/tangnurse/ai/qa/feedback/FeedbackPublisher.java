package com.tangnurse.ai.qa.feedback;

public interface FeedbackPublisher {

    void publish(FeedbackEvent event);
}
