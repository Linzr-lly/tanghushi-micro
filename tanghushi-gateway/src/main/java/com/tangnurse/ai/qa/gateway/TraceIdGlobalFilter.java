package com.tangnurse.ai.qa.gateway;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * C-5 网关入口 traceId：请求无 X-Trace-Id 则生成，有则原样透传。
 *
 * <p>WebFlux 无 Servlet Filter / 线程绑定 MDC，网关层只做 header 注入与响应回写，
 * MDC 由下游 Servlet 服务的 TraceIdFilter 负责，避免 Reactor 上下文切换导致 traceId 丢失。
 */
@Component
@ConditionalOnProperty(name = "tangnurse.observability.trace-enabled", havingValue = "true", matchIfMissing = true)
public class TraceIdGlobalFilter implements GlobalFilter, Ordered {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String traceId = exchange.getRequest().getHeaders().getFirst(TRACE_ID_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "");
        }
        // 注入下游请求头，下游 TraceIdFilter 读取同一值写 MDC
        ServerHttpRequest request = exchange.getRequest().mutate()
                .header(TRACE_ID_HEADER, traceId)
                .build();
        // 响应头回写，调用方可用同一 traceId 检索全链路日志
        exchange.getResponse().getHeaders().set(TRACE_ID_HEADER, traceId);
        return chain.filter(exchange.mutate().request(request).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
