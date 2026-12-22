package com.tangnurse.ai.qa.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;

/** C-5 网关侧契约：无 header 生成 32 位 traceId，有 header 原样透传，响应头回写。 */
class TraceIdGlobalFilterTest {

    private final TraceIdGlobalFilter filter = new TraceIdGlobalFilter();

    @Test
    void generatesAndEchoesTraceIdWhenAbsent() {
        ServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/health").build());
        ServerWebExchange[] captured = new ServerWebExchange[1];
        GatewayFilterChain chain = ex -> {
            captured[0] = ex;
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        String header = captured[0].getRequest().getHeaders().getFirst(TraceIdGlobalFilter.TRACE_ID_HEADER);
        assertThat(header).hasSize(32).matches("[0-9a-f]{32}");
        assertThat(exchange.getResponse().getHeaders().getFirst(TraceIdGlobalFilter.TRACE_ID_HEADER))
                .isEqualTo(header);
    }

    @Test
    void propagatesIncomingHeader() {
        ServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/health")
                .header(TraceIdGlobalFilter.TRACE_ID_HEADER, "caller-supplied-42").build());
        ServerWebExchange[] captured = new ServerWebExchange[1];
        GatewayFilterChain chain = ex -> {
            captured[0] = ex;
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();

        ServerHttpRequest downstream = captured[0].getRequest();
        assertThat(downstream.getHeaders().getFirst(TraceIdGlobalFilter.TRACE_ID_HEADER))
                .isEqualTo("caller-supplied-42");
    }

    @Test
    void runsBeforeRouting() {
        assertThat(filter.getOrder()).isLessThan(0);
    }
}
