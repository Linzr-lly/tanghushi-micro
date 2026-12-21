package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.List;

/**
 * qa → knowledge 的远程传输抽象。
 * C-1 用 RestClient 直连，C-4a 增加 OpenFeign 服务名调用；两者共用同一份契约 DTO。
 */
public interface KnowledgeTransport {

    List<RetrievedChunk> retrieve(RetrieveRequest request);

    /** 仅用于启动日志，说明当前走哪条远程链路。 */
    default String description() {
        return getClass().getSimpleName();
    }
}
