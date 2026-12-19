package com.tangnurse.ai.qa.rerank;

import com.tangnurse.ai.qa.model.RetrievedChunk;

import java.util.List;

public interface RerankClient {

    List<RetrievedChunk> rerank(String query, List<RetrievedChunk> chunks, int topN);
}
