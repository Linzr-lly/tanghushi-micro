package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.observability.TraceContext;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 检索服务唯一对外契约：POST /internal/v1/retrieve。 */
@RestController
@RequestMapping("/internal/v1")
public class KnowledgeRetrieverController {

    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeRetrieverController.class);

    private final KnowledgeRetriever retriever;

    public KnowledgeRetrieverController(KnowledgeRetriever retriever) {
        this.retriever = retriever;
    }

    @PostMapping("/retrieve")
    public List<RetrievedChunk> retrieve(@RequestBody RetrieveRequest request) {
        List<RetrievedChunk> chunks =
                retriever.retrieve(request.originalQuestion(), request.rewrittenQuestion(), request.keywords());
        // C-5：与 qa 侧共享同一 traceId，日志可按响应头 X-Trace-Id 跨服务检索
        LOG.info("远程检索完成 traceId={} chunks={}", TraceContext.current(), chunks.size());
        return chunks;
    }
}
