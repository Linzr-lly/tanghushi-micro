package com.tangnurse.ai.qa.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * C-5 下游 Servlet 服务的 traceId 入口：
 * 从请求头读取网关透传的 X-Trace-Id（无则自建），写入 MDC 与响应头，
 * 请求结束后清理 MDC，防止容器线程池复用导致串号。
 *
 * <p>用 @Order(HIGHEST_PRECEDENCE) 保证在 JWT Filter 与业务代码之前执行；
 * 默认开启，可用 tangnurse.observability.trace-enabled=false 关闭。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(name = "tangnurse.observability.trace-enabled", havingValue = "true", matchIfMissing = true)
public class TraceIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String traceId = request.getHeader(TraceContext.TRACE_ID_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = TraceContext.generate();
        }
        TraceContext.set(traceId);
        response.setHeader(TraceContext.TRACE_ID_HEADER, traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            TraceContext.clear();
        }
    }
}
