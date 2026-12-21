package com.tangnurse.ai.qa.feedback;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * C-4c：反馈消费端的 MQ 拓扑（交换机/队列/绑定）。
 * 默认关闭（consumer-enabled=false），与发布端 feedback.mode=rabbitmq 独立开关：
 * 发布端可只投递不消费，便于分离部署统计服务。
 */
@Configuration
@ConditionalOnProperty(name = "tangnurse.ai.qa.feedback.consumer-enabled", havingValue = "true")
public class FeedbackConsumerConfiguration {

    public static final String QUEUE = "qa.feedback.stat.queue";

    @Bean
    public TopicExchange feedbackExchange(@Value("${tangnurse.ai.qa.rabbit.exchange:qa.exchange}") String exchange) {
        return new TopicExchange(exchange, true, false);
    }

    @Bean
    public Queue feedbackStatQueue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Binding feedbackStatBinding(
            TopicExchange feedbackExchange,
            @Value("${tangnurse.ai.qa.rabbit.routing-key-prefix:qa.feedback.}") String prefix) {
        return BindingBuilder.bind(feedbackStatQueue())
                .to(feedbackExchange)
                .with(prefix + "#");
    }
}
