package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.observability.TraceContext;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * C-5 Feign 跨服务透传：把当前线程 MDC 中的 traceId 写入 Feign 请求头，
 * 使 qa → knowledge-service 的远程检索与入口请求共享同一 traceId。
 *
 * <p>请求头在 RemoteKnowledgeRetriever 的调用线程上执行，MDC 由 TraceIdFilter 填充；
 * 若链路入口不是 HTTP（如定时任务），MDC 为空则不写头，knowledge 侧会自行生成。
 */
@Component
@ConditionalOnProperty(name = "tangnurse.observability.trace-enabled", havingValue = "true", matchIfMissing = true)
public class TraceIdFeignInterceptor implements RequestInterceptor {

    @Override
    public void apply(RequestTemplate template) {
        String traceId = MDC.get(TraceContext.MDC_KEY);
        if (traceId != null && !traceId.isBlank()) {
            template.header(TraceContext.TRACE_ID_HEADER, traceId);
        }
    }
}
