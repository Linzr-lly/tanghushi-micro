package com.tangnurse.ai.qa.model;

/**
 * 检索召回的分块片段。
 * semanticScore 为相关度分（0~1），rerankScore 为 gte-rerank 精排分（0~1，未精排时为 null）。
 * chunkNo / chapter / contentType 为素材服务切块时写入的元数据，用于命中记录与引用展示。
 */
public record RetrievedChunk(
        long chunkId,
        long docId,
        Integer chunkNo,
        String chapter,
        Integer contentType,
        String content,
        double semanticScore,
        Double rerankScore) {

    public static RetrievedChunk of(long chunkId, long docId, String content, double semanticScore) {
        return new RetrievedChunk(chunkId, docId, null, null, null, content, semanticScore, null);
    }

    public static RetrievedChunk of(long chunkId, long docId, String content, double semanticScore, double rerankScore) {
        return new RetrievedChunk(chunkId, docId, null, null, null, content, semanticScore, rerankScore);
    }

    public static RetrievedChunk of(long chunkId, long docId, Integer chunkNo, String chapter, Integer contentType,
                                    String content, double semanticScore) {
        return new RetrievedChunk(chunkId, docId, chunkNo, chapter, contentType, content, semanticScore, null);
    }

    public RetrievedChunk withRerankScore(double score) {
        return new RetrievedChunk(chunkId, docId, chunkNo, chapter, contentType, content, semanticScore, score);
    }
}
