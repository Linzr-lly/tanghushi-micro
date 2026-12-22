package com.tangnurse.ai.qa.observability;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

import static org.assertj.core.api.Assertions.assertThat;

/** C-5 契约：traceId 生成、MDC 写入/清理、请求头透传与响应头回写。 */
class TraceContextTest {

    @AfterEach
    void cleanMdc() {
        TraceContext.clear();
    }

    @Test
    void generateProduces32HexChars() {
        String traceId = TraceContext.generate();
        assertThat(traceId).hasSize(32).matches("[0-9a-f]{32}");
        assertThat(TraceContext.generate()).isNotEqualTo(traceId);
    }

    @Test
    void filterPropagatesIncomingHeaderAndClearsMdc() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceContext.TRACE_ID_HEADER, "incoming-trace-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] seenInChain = new String[1];

        FilterChain chain = (req, res) -> seenInChain[0] = TraceContext.current();
        new TraceIdFilter().doFilter(request, response, chain);

        assertThat(seenInChain[0]).isEqualTo("incoming-trace-123");
        assertThat(response.getHeader(TraceContext.TRACE_ID_HEADER)).isEqualTo("incoming-trace-123");
        assertThat(TraceContext.current()).isNull(); // finally 清理，线程池复用不串号
    }

    @Test
    void filterGeneratesTraceIdWhenHeaderAbsent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] seenInChain = new String[1];

        FilterChain chain = (req, res) -> seenInChain[0] = TraceContext.current();
        new TraceIdFilter().doFilter(request, response, chain);

        assertThat(seenInChain[0]).hasSize(32).matches("[0-9a-f]{32}");
        assertThat(response.getHeader(TraceContext.TRACE_ID_HEADER)).isEqualTo(seenInChain[0]);
        assertThat(TraceContext.current()).isNull();
    }
}
