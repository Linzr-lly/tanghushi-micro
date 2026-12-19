package com.tangnurse.ai.qa.embedding;

/** 显式关闭向量路：ES 仅走 BM25 关键词检索 */
public class NoneEmbeddingClient implements EmbeddingClient {

    @Override
    public float[] embed(String text) {
        return null;
    }
}
