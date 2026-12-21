package com.tangnurse.ai.qa.feedback;

import com.tangnurse.ai.qa.persistence.FeedbackStatRepository;
import com.tangnurse.ai.qa.util.SnowflakeIdGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * C-4c：反馈事件消费者。
 * 幂等落库 (messageId, userId)；解析失败/落库异常时抛异常，由 RabbitMQ 重试，
 * 重复投递因唯一索引 + WHERE NOT EXISTS 不会产生重复记录。
 */
@Component
@ConditionalOnProperty(name = "tangnurse.ai.qa.feedback.consumer-enabled", havingValue = "true")
public class FeedbackConsumer {

    private static final Logger log = LoggerFactory.getLogger(FeedbackConsumer.class);

    private final FeedbackStatRepository repository;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper mapper = new ObjectMapper();

    public FeedbackConsumer(FeedbackStatRepository repository, SnowflakeIdGenerator idGenerator) {
        this.repository = repository;
        this.idGenerator = idGenerator;
    }

    @RabbitListener(queues = FeedbackConsumerConfiguration.QUEUE)
    public void onMessage(String payload) {
        FeedbackEvent event = parse(payload);
        int inserted = repository.insertIfAbsent(idGenerator.nextId(), event);
        if (inserted == 0) {
            log.debug("反馈事件重复投递已忽略: messageId={}, userId={}", event.messageId(), event.userId());
        } else {
            log.info("反馈事件已落库: messageId={}, userId={}, score={}",
                    event.messageId(), event.userId(), event.score());
        }
    }

    /** 供测试与非 MQ 场景直接调用：解析 JSON → 事件 */
    FeedbackEvent parse(String payload) {
        try {
            JsonNode node = mapper.readTree(payload);
            return new FeedbackEvent(
                    node.path("messageId").asLong(),
                    node.path("userId").asLong(),
                    node.path("score").asInt(),
                    node.path("comment").asText(""),
                    node.path("timestamp").asLong());
        } catch (Exception e) {
            throw new IllegalArgumentException("反馈消息解析失败: " + payload, e);
        }
    }
}
