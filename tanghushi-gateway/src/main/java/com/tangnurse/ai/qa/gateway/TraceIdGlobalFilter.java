package com.tangnurse.ai.qa.gateway;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * C-5 网关入口 traceId：请求无 X-Trace-Id 则生成，有则原样透传。
 *
 * <p>用 WebFlux {@link WebFilter} 而非 Gateway {@code GlobalFilter}：
 * GlobalFilter 只在匹配到 lb:// 路由的请求上执行，网关自身的 /health、
 * /actuator/** 等本地端点会漏掉 traceId；WebFilter 覆盖全部入口请求，
 * 同时仍把 traceId 注入下游请求头，由下游 Servlet 服务的 TraceIdFilter 写入 MDC。
 * WebFlux 不写 MDC（Reactor 上下文切换易丢），MDC 只落在 Servlet 服务。
 */
@Component
@ConditionalOnProperty(name = "tangnurse.observability.trace-enabled", havingValue = "true", matchIfMissing = true)
public class TraceIdGlobalFilter implements WebFilter, Ordered {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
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
