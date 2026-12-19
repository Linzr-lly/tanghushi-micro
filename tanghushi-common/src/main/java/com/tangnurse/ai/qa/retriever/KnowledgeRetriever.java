package com.tangnurse.ai.qa.retriever;

import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.List;

/**
 * 慢病知识检索入口。由搜索服务实现：ES 关键词 + 向量混合召回、RRF 融合、gte-rerank 精排后返回前 8 条。
 * 未接入实现时由 RetrievalConfiguration 提供空实现（全部走兜底），不阻塞启动。
 */
public interface KnowledgeRetriever {

    List<RetrievedChunk> retrieve(String originalQuestion, String rewrittenQuestion, List<String> keywords);
}
