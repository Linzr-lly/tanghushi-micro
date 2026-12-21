package com.tangnurse.ai.qa.feedback;

import com.tangnurse.ai.qa.persistence.FeedbackStatRepository;
import com.tangnurse.ai.qa.util.SnowflakeIdGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * C-4c：反馈消费端解析与幂等落库验证（真实 H2，不连 RabbitMQ）。
 * consumer-enabled 默认 false，故 @RabbitListener 不启动，仅验证纯逻辑。
 */
@SpringBootTest(properties = "spring.ai.dashscope.api-key=test-key")
@ActiveProfiles("test")
class FeedbackConsumerTest {

    @Autowired
    private FeedbackStatRepository repository;

    @Autowired
    private SnowflakeIdGenerator idGenerator;

    @Test
    void parsesPublisherPayload() {
        FeedbackConsumer consumer = new FeedbackConsumer(repository, idGenerator);
        String payload = "{\"messageId\":1001,\"userId\":2002,\"score\":-1,\"comment\":\"答非所问\",\"timestamp\":1700000000000}";
        FeedbackEvent event = consumer.parse(payload);
        assertEquals(1001L, event.messageId());
        assertEquals(2002L, event.userId());
        assertEquals(-1, event.score());
        assertEquals("答非所问", event.comment());
        assertEquals(1700000000000L, event.timestamp());
    }

    @Test
    void duplicateDeliveryIsIdempotent() {
        FeedbackEvent event = new FeedbackEvent(3001L, 4001L, 1, "有用", System.currentTimeMillis());

        int first = repository.insertIfAbsent(idGenerator.nextId(), event);
        int second = repository.insertIfAbsent(idGenerator.nextId(), event);

        assertEquals(1, first, "首次投递应插入");
        assertEquals(0, second, "重复投递应幂等忽略");
        assertEquals(1, repository.countByMessageAndUser(3001L, 4001L), "库中只应有一条记录");
    }

    @Test
    void differentUsersSameMessageAreDistinct() {
        FeedbackEvent u1 = new FeedbackEvent(5001L, 6001L, 1, "", System.currentTimeMillis());
        FeedbackEvent u2 = new FeedbackEvent(5001L, 6002L, -1, "", System.currentTimeMillis());

        assertEquals(1, repository.insertIfAbsent(idGenerator.nextId(), u1));
        assertEquals(1, repository.insertIfAbsent(idGenerator.nextId(), u2));
        assertEquals(1, repository.countByMessageAndUser(5001L, 6001L));
        assertEquals(1, repository.countByMessageAndUser(5001L, 6002L));
    }

    @Test
    void injectableRepositoryIsReady() {
        assertNotNull(repository);
        assertNotNull(idGenerator);
        assertNotNull(idGenerator.nextId());
    }
}
