package com.tangnurse.ai.qa.config;

import com.tangnurse.ai.qa.embedding.EmbeddingClient;
import com.tangnurse.ai.qa.retriever.EsRestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ES 模式启动自检：索引不存在则按 mapping 创建；索引为空时把 data/knowledge_base.json
 * 向量化后 bulk 灌入（仅在 es.bootstrap=true 且 retrieval.mode=es 时执行）。
 * 任何失败只告警，不阻塞启动，检索侧会自动降级为关键词/兜底。
 */
@Component
@ConditionalOnProperty(name = "tangnurse.ai.qa.retrieval.mode", havingValue = "es")
public class EsIndexInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EsIndexInitializer.class);
    private static final int BULK_BATCH = 50;

    private final EsRestClient es;
    private final EmbeddingClient embeddingClient;
    private final QaRuntimeProperties runtime;
    private final ObjectMapper mapper = new ObjectMapper();

    public EsIndexInitializer(EsRestClient es, EmbeddingClient embeddingClient, QaRuntimeProperties runtime) {
        this.es = es;
        this.embeddingClient = embeddingClient;
        this.runtime = runtime;
    }

    @Override
    public void run(ApplicationArguments args) {
        QaRuntimeProperties.Es cfg = runtime.getEs();
        if (!cfg.isBootstrap()) {
            log.info("ES bootstrap 已关闭，假定索引 {} 已由外部维护", cfg.getIndex());
            return;
        }
        try {
            if (!es.indexExists()) {
                String mapping = readClasspath(cfg.getMapping());
                es.createIndex(mapping);
                log.info("ES 索引 {} 已创建（mapping={}）", cfg.getIndex(), cfg.getMapping());
            }
            long existing = es.count();
            if (existing > 0) {
                log.info("ES 索引 {} 已有 {} 条片段，跳过灌库", cfg.getIndex(), existing);
                return;
            }
            List<KnowledgeChunk> chunks = loadChunks();
            if (chunks.isEmpty()) {
                log.warn("知识片段为空，跳过 ES 灌库");
                return;
            }
            int written = 0;
            for (int from = 0; from < chunks.size(); from += BULK_BATCH) {
                List<KnowledgeChunk> slice = chunks.subList(from, Math.min(chunks.size(), from + BULK_BATCH));
                List<float[]> vectors = embedBatch(slice);
                StringBuilder ndjson = new StringBuilder();
                for (int i = 0; i < slice.size(); i++) {
                    KnowledgeChunk chunk = slice.get(i);
                    String id = Long.toString(chunk.chunkId());
                    ndjson.append(mapper.writeValueAsString(Map.of("index",
                            Map.of("_index", cfg.getIndex(), "_id", id)))).append('\n');
                    Map<String, Object> doc = new LinkedHashMap<>();
                    doc.put("chunk_id", chunk.chunkId());
                    doc.put("doc_id", chunk.docId());
                    doc.put("chunk_no", chunk.chunkNo());
                    doc.put("title", chunk.title());
                    doc.put("content", chunk.content());
                    doc.put("chapter", chunk.chapter());
                    doc.put("content_type", chunk.contentType());
                    float[] vector = vectors.get(i);
                    if (vector != null && vector.length > 0) {
                        List<Float> values = new ArrayList<>(vector.length);
                        for (float v : vector) {
                            values.add(v);
                        }
                        doc.put("emb", values);
                    }
                    ndjson.append(mapper.writeValueAsString(doc)).append('\n');
                }
                es.bulk(ndjson.toString());
                written += slice.size();
            }
            es.refresh();
            log.info("ES 索引 {} 灌库完成：{} 条片段（embedding={}）", cfg.getIndex(), written,
                    embeddingClient == null ? "none" : embeddingClient.getClass().getSimpleName());
        } catch (Exception e) {
            log.warn("ES 索引初始化失败，检索将自动降级: {}", e.toString());
        }
    }

    private List<float[]> embedBatch(List<KnowledgeChunk> chunks) {
        List<float[]> out = new ArrayList<>(chunks.size());
        if (embeddingClient == null) {
            for (int i = 0; i < chunks.size(); i++) {
                out.add(null);
            }
            return out;
        }
        try {
            List<String> texts = chunks.stream().map(c -> c.title() + " " + c.content()).toList();
            return embeddingClient.embedBatch(texts);
        } catch (Exception e) {
            log.warn("知识片段向量化失败，索引仅写入文本字段: {}", e.toString());
            for (int i = 0; i < chunks.size(); i++) {
                out.add(null);
            }
            return out;
        }
    }

    private String readClasspath(String path) throws Exception {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private List<KnowledgeChunk> loadChunks() throws Exception {
        try (InputStream in = new ClassPathResource("data/knowledge_base.json").getInputStream()) {
            JsonNode root = mapper.readTree(in);
            List<KnowledgeChunk> chunks = new ArrayList<>();
            for (JsonNode node : root) {
                long docId = node.path("docId").asLong(0L);
                int chunkNo = node.path("chunkNo").asInt(0);
                chunks.add(new KnowledgeChunk(docId * 1000L + chunkNo, docId, chunkNo,
                        node.path("title").asText(""), node.path("chapter").asText(""),
                        node.path("contentType").asInt(0), node.path("content").asText("")));
            }
            return chunks;
        }
    }

    private record KnowledgeChunk(long chunkId, long docId, int chunkNo, String title,
                                  String chapter, int contentType, String content) {
    }
}
