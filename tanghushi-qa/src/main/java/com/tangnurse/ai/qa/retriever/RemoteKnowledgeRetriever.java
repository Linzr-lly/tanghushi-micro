package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.function.Supplier;

/**
 * 通过远程服务调用 knowledge-service 的检索实现。
 * 传输层可以是 C-1 的 RestClient 直连，也可以是 C-4a 的 OpenFeign 服务名调用；
 * C-6 在传输层外叠加 Resilience4j 限流 + 熔断，异常统一降级到本地内存检索。
 */
public class RemoteKnowledgeRetriever implements KnowledgeRetriever {

    /** 全小写实例名：Boot 环境变量宽松绑定会把实例名转为小写，避免生成双实例 */
    public static final String INSTANCE = "knowledgeretrieval";

    private static final Logger log = LoggerFactory.getLogger(RemoteKnowledgeRetriever.class);

    private final KnowledgeTransport transport;
    private final KnowledgeRetriever fallback;
    private final CircuitBreaker circuitBreaker;
    private final RateLimiter rateLimiter;

    /** 保留 C-1 构造函数，供历史测试与本地直连模式使用（无熔断/限流）。 */
    public RemoteKnowledgeRetriever(String url, KnowledgeRetriever fallback) {
        this(new RestKnowledgeTransport(url), fallback);
    }

    public RemoteKnowledgeRetriever(KnowledgeTransport transport, KnowledgeRetriever fallback) {
        this(transport, fallback, null, null);
    }

    public RemoteKnowledgeRetriever(KnowledgeTransport transport, KnowledgeRetriever fallback,
                                    CircuitBreakerRegistry circuitBreakerRegistry,
                                    RateLimiterRegistry rateLimiterRegistry) {
        this.transport = transport;
        this.fallback = fallback;
        this.circuitBreaker = circuitBreakerRegistry != null
                ? circuitBreakerRegistry.circuitBreaker(INSTANCE) : null;
        this.rateLimiter = rateLimiterRegistry != null
                ? rateLimiterRegistry.rateLimiter(INSTANCE) : null;
        log.info("知识检索远程链路已启用: {}（熔断={} 限流={}）", transport.description(),
                circuitBreaker != null ? "on" : "off", rateLimiter != null ? "on" : "off");
    }

    @Override
    public List<RetrievedChunk> retrieve(String originalQuestion, String rewrittenQuestion, List<String> keywords) {
        try {
            if (rateLimiter != null && !rateLimiter.acquirePermission()) {
                throw RequestNotPermitted.createRequestNotPermitted(rateLimiter);
            }
            Supplier<List<RetrievedChunk>> call = () -> {
                RetrieveRequest request = new RetrieveRequest(originalQuestion, rewrittenQuestion, keywords, 8);
                return transport.retrieve(request);
            };
            return circuitBreaker != null
                    ? CircuitBreaker.decorateSupplier(circuitBreaker, call).get()
                    : call.get();
        } catch (Exception e) {
            log.warn("远程检索受限或失败，降级为本地内存检索: {} (cb={})",
                    e.toString(), circuitBreaker != null ? circuitBreaker.getState() : "disabled");
            return fallback.retrieve(originalQuestion, rewrittenQuestion, keywords);
        }
    }
}
