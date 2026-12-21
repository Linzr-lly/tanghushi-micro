package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.dto.RetrieveRequest;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** C-4a：OpenFeign 传输实现，服务发现交给 Nacos。 */
public class FeignKnowledgeTransport implements KnowledgeTransport {

    private static final Logger log = LoggerFactory.getLogger(FeignKnowledgeTransport.class);

    private final KnowledgeRetrieverClient client;

    public FeignKnowledgeTransport(KnowledgeRetrieverClient client) {
        this.client = client;
        log.info("知识检索走远程服务 Feign: knowledge-service（connect=2s, read=3s）");
    }

    @Override
    public List<RetrievedChunk> retrieve(RetrieveRequest request) {
        List<RetrievedChunk> chunks = client.retrieve(request);
        if (chunks == null) {
            throw new IllegalStateException("empty feign response");
        }
        return chunks;
    }

    @Override
    public String description() {
        return "feign:knowledge-service";
    }
}
