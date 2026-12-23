package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** C-6：验证熔断状态机与限流拒绝均触发本地内存降级，业务侧不抛 500。 */
class RemoteKnowledgeRetrieverResilienceTest {

    private static final KnowledgeRetriever FALLBACK =
            (q, r, k) -> List.of(RetrievedChunk.of(999L, 9L, "降级片段", 0.1));

    private static CircuitBreakerRegistry cbRegistry() {
        return CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .minimumNumberOfCalls(4)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build());
    }

    @Test
    void circuitBreakerOpensOnRepeatedFailureAndDegrades() {
        CircuitBreakerRegistry registry = cbRegistry();
        KnowledgeTransport failing = request -> {
            throw new KnowledgeRemoteUnavailableException(new RuntimeException("connection refused"));
        };
        RemoteKnowledgeRetriever retriever = new RemoteKnowledgeRetriever(failing, FALLBACK, registry, null);

        for (int i = 0; i < 4; i++) {
            assertThat(retriever.retrieve("问题", "问题", List.of("问题")))
                    .extracting(RetrievedChunk::content).containsExactly("降级片段");
        }
        assertThat(registry.circuitBreaker(RemoteKnowledgeRetriever.INSTANCE).getState().name()).isEqualTo("OPEN");

        // OPEN 后应快速失败，不再打到下游
        AtomicInteger calls = new AtomicInteger();
        KnowledgeTransport counting = request -> {
            calls.incrementAndGet();
            return List.of();
        };
        RemoteKnowledgeRetriever openRetriever = new RemoteKnowledgeRetriever(counting, FALLBACK, registry, null);
        assertThat(openRetriever.retrieve("问题", "问题", List.of("问题"))).hasSize(1);
        assertThat(calls.get()).isZero();
    }

    @Test
    void rateLimiterRejectionDegradesWithoutCountingAsCircuitFailure() {
        CircuitBreakerRegistry cb = cbRegistry();
        RateLimiterRegistry rl = RateLimiterRegistry.of(RateLimiterConfig.custom()
                .limitForPeriod(1)
                .limitRefreshPeriod(Duration.ofSeconds(60))
                .timeoutDuration(Duration.ZERO)
                .build());
        KnowledgeTransport ok = request -> List.of(RetrievedChunk.of(1L, 1L, "远程片段", 0.9));
        RemoteKnowledgeRetriever retriever = new RemoteKnowledgeRetriever(ok, FALLBACK, cb, rl);

        assertThat(retriever.retrieve("问题", "问题", List.of("问题")))
                .extracting(RetrievedChunk::content).containsExactly("远程片段");
        assertThat(retriever.retrieve("问题", "问题", List.of("问题")))
                .extracting(RetrievedChunk::content).containsExactly("降级片段");
        assertThat(cb.circuitBreaker(RemoteKnowledgeRetriever.INSTANCE).getState().name()).isEqualTo("CLOSED");
    }

    @Test
    void rateLimiterRejectsBeyondQuota() {
        RateLimiterRegistry rl = RateLimiterRegistry.of(RateLimiterConfig.custom()
                .limitForPeriod(2)
                .limitRefreshPeriod(Duration.ofSeconds(60))
                .timeoutDuration(Duration.ZERO)
                .build());
        assertThat(rl.rateLimiter(RemoteKnowledgeRetriever.INSTANCE).acquirePermission()).isTrue();
        assertThat(rl.rateLimiter(RemoteKnowledgeRetriever.INSTANCE).acquirePermission()).isTrue();
        assertThat(rl.rateLimiter(RemoteKnowledgeRetriever.INSTANCE).acquirePermission()).isFalse();
    }
}
