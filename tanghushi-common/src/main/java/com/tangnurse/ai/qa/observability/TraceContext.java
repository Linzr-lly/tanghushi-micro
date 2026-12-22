package com.tangnurse.ai.qa.observability;

import org.slf4j.MDC;

import java.util.UUID;

/**
 * C-5 全链路追踪的常量与生成逻辑。
 *
 * <p>网关在入口生成/透传 {@code X-Trace-Id}，下游 Servlet 服务把该值写入 SLF4J MDC，
 * Feign 调用再从 MDC 取出写回请求头，从而形成「网关 → qa → knowledge」一条可检索的日志链。
 * 不引入 Micrometer Tracing / SkyWalking 等重型依赖，个人项目用轻量 header 方案即可覆盖排障需求。
 */
public final class TraceContext {

    /** HTTP 请求头名，网关与所有下游服务共用。 */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    /** MDC key，日志 pattern 用 %X{traceId} 取值。 */
    public static final String MDC_KEY = "traceId";

    private TraceContext() {
    }

    /** 生成 32 位无横线 UUID，作为单次请求的 traceId。 */
    public static String generate() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /** 读取当前线程的 traceId；未初始化返回 null。 */
    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /** 写入当前线程 MDC。 */
    public static void set(String traceId) {
        MDC.put(MDC_KEY, traceId);
    }

    /** 清理当前线程 MDC，务必在 finally 中调用，避免线程池复用串号。 */
    public static void clear() {
        MDC.remove(MDC_KEY);
    }
}
