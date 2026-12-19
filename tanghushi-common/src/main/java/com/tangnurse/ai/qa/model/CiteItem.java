package com.tangnurse.ai.qa.model;

/**
 * 回答的引用条目（对应表 14 知识命中）。score 取精排分，未精排时取相关度分。
 */
public record CiteItem(long docId, long chunkId, Integer chunkNo, String chapter, Integer contentType, double score) {

    public static CiteItem from(RetrievedChunk chunk) {
        double s = chunk.rerankScore() != null ? chunk.rerankScore() : chunk.semanticScore();
        return new CiteItem(chunk.docId(), chunk.chunkId(), chunk.chunkNo(), chunk.chapter(), chunk.contentType(), s);
    }
}
