package com.tangnurse.ai.qa.feedback;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * RabbitMQ 反馈发布：topic 交换机 qa.exchange，路由键 qa.feedback.{userId}。
 * 消费端为定时任务服务，统计点踩率与高频未答问题。
 */
public class RabbitFeedbackPublisher implements FeedbackPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final String exchange;
    private final String routingKeyPrefix;
    private final ObjectMapper mapper = new ObjectMapper();

    public RabbitFeedbackPublisher(RabbitTemplate rabbitTemplate, String exchange, String routingKeyPrefix) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.routingKeyPrefix = routingKeyPrefix;
    }

    @Override
    public void publish(FeedbackEvent event) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("messageId", event.messageId());
        body.put("userId", event.userId());
        body.put("score", event.score());
        body.put("comment", event.comment());
        body.put("timestamp", event.timestamp());
        rabbitTemplate.convertAndSend(exchange, routingKeyPrefix + event.userId(), mapper.writeValueAsString(body));
    }
}
