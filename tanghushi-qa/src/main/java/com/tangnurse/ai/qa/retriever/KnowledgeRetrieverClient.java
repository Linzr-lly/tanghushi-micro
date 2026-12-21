package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * C-4a：通过 Nacos 服务名调用 knowledge-service。
 * 服务端契约与 C-1 完全一致：POST /internal/v1/retrieve，DTO 仍来自 common。
 */
@FeignClient(name = "knowledge-service", fallbackFactory = KnowledgeFallbackFactory.class)
public interface KnowledgeRetrieverClient {

    @PostMapping("/internal/v1/retrieve")
    List<RetrievedChunk> retrieve(@RequestBody RetrieveRequest request);
}
