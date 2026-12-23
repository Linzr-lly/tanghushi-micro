package com.tangnurse.ai.qa.retriever;

/**
 * Feign 远程检索不可用信号。
 * 由 {@link KnowledgeFallbackFactory} 抛出，让 Resilience4j 熔断状态机统计真实失败，
 * 最终降级统一由 {@link RemoteKnowledgeRetriever} 执行，避免两层静默吞异常。
 */
public class KnowledgeRemoteUnavailableException extends RuntimeException {

    public KnowledgeRemoteUnavailableException(Throwable cause) {
        super("knowledge-service 远程检索不可用: " + cause, cause);
    }
}
