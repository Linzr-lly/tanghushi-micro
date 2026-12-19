package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 检索服务唯一对外契约：POST /internal/v1/retrieve。 */
@RestController
@RequestMapping("/internal/v1")
public class KnowledgeRetrieverController {

    private final KnowledgeRetriever retriever;

    public KnowledgeRetrieverController(KnowledgeRetriever retriever) {
        this.retriever = retriever;
    }

    @PostMapping("/retrieve")
    public List<RetrievedChunk> retrieve(@RequestBody RetrieveRequest request) {
        return retriever.retrieve(request.originalQuestion(), request.rewrittenQuestion(), request.keywords());
    }
}
