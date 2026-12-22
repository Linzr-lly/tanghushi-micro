package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.observability.TraceContext;
import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;

/** C-5 契约：qa → knowledge 的 Feign 调用把 MDC traceId 写入请求头。 */
class TraceIdFeignInterceptorTest {

    private final TraceIdFeignInterceptor interceptor = new TraceIdFeignInterceptor();

    @AfterEach
    void cleanMdc() {
        TraceContext.clear();
    }

    @Test
    void writesTraceIdHeaderFromMdc() {
        TraceContext.set("trace-across-feign-777");
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        Collection<String> headers = template.headers().get(TraceContext.TRACE_ID_HEADER);
        assertThat(headers).containsExactly("trace-across-feign-777");
    }

    @Test
    void skipsHeaderWhenMdcEmpty() {
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers()).doesNotContainKey(TraceContext.TRACE_ID_HEADER);
    }
}
