package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 通过远程服务调用 knowledge-service 的检索实现。
 * 传输层可以是 C-1 的 RestClient 直连，也可以是 C-4a 的 OpenFeign 服务名调用；
 * 服务端不可达/超时/坏响应时统一降级到本地内存检索，保证问答链路不中断。
 */
public class RemoteKnowledgeRetriever implements KnowledgeRetriever {

    private static final Logger log = LoggerFactory.getLogger(RemoteKnowledgeRetriever.class);

    private final KnowledgeTransport transport;
    private final KnowledgeRetriever fallback;

    /** 保留 C-1 构造函数，供历史测试与本地直连模式使用。 */
    public RemoteKnowledgeRetriever(String url, KnowledgeRetriever fallback) {
        this(new RestKnowledgeTransport(url), fallback);
    }

    public RemoteKnowledgeRetriever(KnowledgeTransport transport, KnowledgeRetriever fallback) {
        this.transport = transport;
        this.fallback = fallback;
        log.info("知识检索远程链路已启用: {}", transport.description());
    }

    @Override
    public List<RetrievedChunk> retrieve(String originalQuestion, String rewrittenQuestion, List<String> keywords) {
        try {
            RetrieveRequest request = new RetrieveRequest(originalQuestion, rewrittenQuestion, keywords, 8);
            return transport.retrieve(request);
        } catch (Exception e) {
            log.warn("远程检索失败，降级为本地内存检索: {}", e.toString());
            return fallback.retrieve(originalQuestion, rewrittenQuestion, keywords);
        }
    }
}
