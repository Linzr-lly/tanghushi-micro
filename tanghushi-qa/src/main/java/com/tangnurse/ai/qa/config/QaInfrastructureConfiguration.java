package com.tangnurse.ai.qa.config;

import com.tangnurse.ai.qa.answer.AnswerGenerator;
import com.tangnurse.ai.qa.answer.ExtractiveAnswerGenerator;
import com.tangnurse.ai.qa.answer.LlmAnswerGenerator;
import com.tangnurse.ai.qa.answer.RoutingAnswerGenerator;
import com.tangnurse.ai.qa.cache.HotAnswerCache;
import com.tangnurse.ai.qa.cache.InMemoryHotAnswerCache;
import com.tangnurse.ai.qa.cache.RedisHotAnswerCache;
import com.tangnurse.ai.qa.context.InMemorySessionContextStore;
import com.tangnurse.ai.qa.context.RedisSessionContextStore;
import com.tangnurse.ai.qa.context.SessionContextStore;
import com.tangnurse.ai.qa.feedback.FeedbackPublisher;
import com.tangnurse.ai.qa.feedback.InMemoryFeedbackPublisher;
import com.tangnurse.ai.qa.feedback.RabbitFeedbackPublisher;
import com.tangnurse.ai.qa.llm.LlmClient;
import com.tangnurse.ai.qa.rerank.NoopRerankClient;
import com.tangnurse.ai.qa.retriever.FeignKnowledgeTransport;
import com.tangnurse.ai.qa.retriever.InMemoryKnowledgeRetriever;
import com.tangnurse.ai.qa.retriever.KnowledgeFallbackFactory;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import com.tangnurse.ai.qa.retriever.KnowledgeRetrieverClient;
import com.tangnurse.ai.qa.retriever.KnowledgeTransport;
import com.tangnurse.ai.qa.retriever.RemoteKnowledgeRetriever;
import com.tangnurse.ai.qa.retriever.RestKnowledgeTransport;
import com.tangnurse.ai.qa.util.SnowflakeIdGenerator;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 问答服务装配（C-1 拆分后）：
 * retrieval 走 knowledge-service（remote），远程失败降级为本地内存检索；
 * context/cache/feedback/answer 仍在本服务内按开关切换。
 */
@Configuration
@EnableScheduling
public class QaInfrastructureConfiguration {

    private static final Logger log = LoggerFactory.getLogger(QaInfrastructureConfiguration.class);

    @Bean
    public SnowflakeIdGenerator snowflakeIdGenerator() {
        return new SnowflakeIdGenerator(1L);
    }

    // ---------------- retriever ----------------

    /** Feign 失败时专用的本地检索 Bean，不参与主检索注入（remote Bean 上有 @Primary）。 */
    @Bean
    public KnowledgeRetriever feignFallbackRetriever(QaRuntimeProperties runtime) {
        return buildLocalRetriever(runtime);
    }

    @Bean
    public KnowledgeFallbackFactory knowledgeFallbackFactory(
            @Qualifier("feignFallbackRetriever") KnowledgeRetriever fallback) {
        return new KnowledgeFallbackFactory(fallback);
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "tangnurse.ai.qa.knowledge.mode", havingValue = "remote", matchIfMissing = true)
    public KnowledgeRetriever remoteKnowledgeRetriever(
            @Value("${tangnurse.ai.qa.knowledge.url:http://localhost:8083}") String url,
            @Value("${tangnurse.ai.qa.knowledge.client-mode:rest}") String clientMode,
            @Value("${tangnurse.observability.resilience.enabled:true}") boolean resilienceEnabled,
            KnowledgeRetrieverClient feignClient,
            ObjectProvider<CircuitBreakerRegistry> circuitBreakerRegistry,
            ObjectProvider<RateLimiterRegistry> rateLimiterRegistry,
            QaRuntimeProperties runtime) {
        KnowledgeTransport transport = "feign".equalsIgnoreCase(clientMode)
                ? new FeignKnowledgeTransport(feignClient)
                : new RestKnowledgeTransport(url);
        return new RemoteKnowledgeRetriever(transport, buildLocalRetriever(runtime),
                resilienceEnabled ? circuitBreakerRegistry.getIfAvailable() : null,
                resilienceEnabled ? rateLimiterRegistry.getIfAvailable() : null);
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.knowledge.mode", havingValue = "local")
    public KnowledgeRetriever localKnowledgeRetriever(QaRuntimeProperties runtime) {
        return buildLocalRetriever(runtime);
    }

    private KnowledgeRetriever buildLocalRetriever(QaRuntimeProperties runtime) {
        List<InMemoryKnowledgeRetriever.KnowledgeChunk> chunks = loadKnowledgeChunks();
        log.info("知识检索使用本地内存模式，加载知识片段 {} 条", chunks.size());
        return new InMemoryKnowledgeRetriever(chunks, new NoopRerankClient(),
                runtime.getRetrieval().getTopK(), runtime.getRetrieval().getRrfK());
    }

    // ---------------- context ----------------

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.context.mode", havingValue = "memory", matchIfMissing = true)
    public SessionContextStore memorySessionContextStore(QaRuntimeProperties runtime) {
        return new InMemorySessionContextStore(Duration.ofMinutes(runtime.getContext().getTtlMinutes()));
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.context.mode", havingValue = "redis")
    public SessionContextStore redisSessionContextStore(StringRedisTemplate redis, QaRuntimeProperties runtime) {
        return new RedisSessionContextStore(redis, Duration.ofMinutes(runtime.getContext().getTtlMinutes()));
    }

    // ---------------- cache ----------------

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.cache.mode", havingValue = "memory", matchIfMissing = true)
    public HotAnswerCache memoryHotAnswerCache(QaRuntimeProperties runtime) {
        return new InMemoryHotAnswerCache(runtime.getCache().getFreqThreshold(),
                Duration.ofMinutes(runtime.getCache().getTtlMinutes()));
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.cache.mode", havingValue = "redis")
    public HotAnswerCache redisHotAnswerCache(StringRedisTemplate redis, QaRuntimeProperties runtime) {
        return new RedisHotAnswerCache(redis, runtime.getCache().getFreqThreshold(),
                Duration.ofMinutes(runtime.getCache().getTtlMinutes()));
    }

    // ---------------- feedback ----------------

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.feedback.mode", havingValue = "memory", matchIfMissing = true)
    public FeedbackPublisher inMemoryFeedbackPublisher() {
        return new InMemoryFeedbackPublisher();
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.feedback.mode", havingValue = "rabbitmq")
    public FeedbackPublisher rabbitFeedbackPublisher(RabbitTemplate rabbitTemplate, QaRuntimeProperties runtime) {
        return new RabbitFeedbackPublisher(rabbitTemplate,
                runtime.getRabbit().getExchange(), runtime.getRabbit().getRoutingKeyPrefix());
    }

    // ---------------- answer ----------------

    @Bean
    public ExtractiveAnswerGenerator extractiveAnswerGenerator() {
        return new ExtractiveAnswerGenerator();
    }

    @Bean
    public AnswerGenerator answerGenerator(ExtractiveAnswerGenerator extractive,
                                           LlmClient llmClient,
                                           QaRuntimeProperties runtime,
                                           @Value("${spring.ai.dashscope.api-key:}") String apiKey) {
        AnswerGenerator llm = (apiKey != null && !apiKey.isBlank()) ? new LlmAnswerGenerator(llmClient) : null;
        if (llm == null) {
            log.info("未配置 DASHSCOPE_API_KEY，回答生成走抽取式降级");
        }
        return new RoutingAnswerGenerator(runtime.getAnswer().getMode(), llm, extractive);
    }

    private List<InMemoryKnowledgeRetriever.KnowledgeChunk> loadKnowledgeChunks() {
        ObjectMapper mapper = new ObjectMapper();
        try (InputStream in = new ClassPathResource("data/knowledge_base.json").getInputStream()) {
            JsonNode root = mapper.readTree(in);
            List<InMemoryKnowledgeRetriever.KnowledgeChunk> chunks = new ArrayList<>();
            for (JsonNode node : root) {
                chunks.add(new InMemoryKnowledgeRetriever.KnowledgeChunk(
                        node.path("docId").asLong(),
                        node.path("chunkNo").asInt(),
                        node.path("title").asText(""),
                        node.path("chapter").asText(""),
                        node.path("contentType").asInt(),
                        node.path("content").asText("")));
            }
            return chunks;
        } catch (Exception e) {
            throw new IllegalStateException("加载 data/knowledge_base.json 失败", e);
        }
    }
}
