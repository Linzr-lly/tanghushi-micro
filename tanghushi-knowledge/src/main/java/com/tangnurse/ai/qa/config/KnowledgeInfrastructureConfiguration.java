package com.tangnurse.ai.qa.config;

import com.tangnurse.ai.qa.embedding.DashScopeEmbeddingClient;
import com.tangnurse.ai.qa.embedding.EmbeddingClient;
import com.tangnurse.ai.qa.embedding.HashingEmbeddingClient;
import com.tangnurse.ai.qa.embedding.NoneEmbeddingClient;
import com.tangnurse.ai.qa.rerank.DashScopeRerankClient;
import com.tangnurse.ai.qa.rerank.NoopRerankClient;
import com.tangnurse.ai.qa.rerank.RerankClient;
import com.tangnurse.ai.qa.retriever.EsKnowledgeRetriever;
import com.tangnurse.ai.qa.retriever.EsRestClient;
import com.tangnurse.ai.qa.retriever.InMemoryKnowledgeRetriever;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** 检索服务装配：ES 混合检索为主、内存检索可回退；embedding/rerank 按 Key 与开关切换。 */
@Configuration
public class KnowledgeInfrastructureConfiguration {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeInfrastructureConfiguration.class);

    @Bean
    public RerankClient rerankClient(QaRuntimeProperties runtime,
                                     @Value("${spring.ai.dashscope.api-key:}") String apiKey) {
        QaRuntimeProperties.Rerank cfg = runtime.getRerank();
        if (cfg.isEnabled() && apiKey != null && !apiKey.isBlank()) {
            log.info("精排已启用: model={}, topN={}", cfg.getModel(), cfg.getTopN());
            return new DashScopeRerankClient(apiKey, cfg.getModel(), cfg.getTimeoutMs());
        }
        return new NoopRerankClient();
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.retrieval.mode", havingValue = "memory", matchIfMissing = true)
    public KnowledgeRetriever memoryKnowledgeRetriever(QaRuntimeProperties runtime, RerankClient rerankClient) {
        List<InMemoryKnowledgeRetriever.KnowledgeChunk> chunks = loadKnowledgeChunks();
        log.info("知识检索使用内存模式，加载知识片段 {} 条", chunks.size());
        return new InMemoryKnowledgeRetriever(chunks, rerankClient,
                runtime.getRetrieval().getTopK(), runtime.getRetrieval().getRrfK());
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.retrieval.mode", havingValue = "es")
    public EsRestClient esRestClient(QaRuntimeProperties runtime) {
        QaRuntimeProperties.Es cfg = runtime.getEs();
        return new EsRestClient(cfg.getUrl(), cfg.getIndex(), cfg.getUsername(), cfg.getPassword(),
                cfg.getTimeoutMs());
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.retrieval.mode", havingValue = "es")
    public EmbeddingClient embeddingClient(QaRuntimeProperties runtime,
                                           @Value("${spring.ai.dashscope.api-key:}") String apiKey) {
        QaRuntimeProperties.Es.Embedding cfg = runtime.getEs().getEmbedding();
        boolean hasKey = apiKey != null && !apiKey.isBlank();
        String mode = "auto".equalsIgnoreCase(cfg.getMode())
                ? (hasKey ? "dashscope" : "hash")
                : cfg.getMode().toLowerCase();
        if ("none".equals(mode)) {
            log.info("ES 向量路已关闭，仅 BM25 关键词检索");
            return new NoneEmbeddingClient();
        }
        if ("dashscope".equals(mode)) {
            if (!hasKey) {
                log.warn("embedding.mode=dashscope 但未配置 DASHSCOPE_API_KEY，降级为本地哈希向量");
            } else {
                log.info("问句向量化使用百炼 {}（{} 维）", cfg.getModel(), cfg.getDimension());
                return new DashScopeEmbeddingClient(apiKey, cfg.getModel(), cfg.getDimension(), cfg.getTimeoutMs());
            }
        }
        log.warn("问句向量化使用本地哈希向量（非语义向量）；生产请配置 DASHSCOPE_API_KEY");
        return new HashingEmbeddingClient(cfg.getDimension());
    }

    @Bean
    @ConditionalOnProperty(name = "tangnurse.ai.qa.retrieval.mode", havingValue = "es")
    public KnowledgeRetriever esKnowledgeRetriever(QaRuntimeProperties runtime, EsRestClient es,
                                                   EmbeddingClient embeddingClient, RerankClient rerankClient) {
        QaRuntimeProperties.Es cfg = runtime.getEs();
        QaRuntimeProperties.Retrieval retrieval = runtime.getRetrieval();
        log.info("知识检索使用 ES 混合模式: {}/{}, BM25 + kNN(k={}) + RRF(k={})",
                cfg.getUrl(), cfg.getIndex(), cfg.getKnnK(), retrieval.getRrfK());
        return new EsKnowledgeRetriever(es, embeddingClient, rerankClient,
                retrieval.getTopK(), retrieval.getRrfK(), cfg.getKnnK(), cfg.getNumCandidates(),
                cfg.getCandidateMultiplier(), cfg.getVectorWeight(), cfg.getMinScore(), cfg.getScoreFloorRatio());
    }

    private List<InMemoryKnowledgeRetriever.KnowledgeChunk> loadKnowledgeChunks() {
        ObjectMapper mapper = new ObjectMapper();
        try (InputStream in = new ClassPathResource("data/knowledge_base.json").getInputStream()) {
            JsonNode root = mapper.readTree(in);
            List<InMemoryKnowledgeRetriever.KnowledgeChunk> chunks = new ArrayList<>();
            for (JsonNode node : root) {
                chunks.add(new InMemoryKnowledgeRetriever.KnowledgeChunk(
                        node.path("docId").asLong(), node.path("chunkNo").asInt(),
                        node.path("title").asText(""), node.path("chapter").asText(""),
                        node.path("contentType").asInt(), node.path("content").asText("")));
            }
            return chunks;
        } catch (Exception e) {
            throw new IllegalStateException("加载 data/knowledge_base.json 失败", e);
        }
    }
}
