package com.tangnurse.ai.qa.persistence;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class HitRepository {

    private static final String COLUMNS = "id, message_id, doc_id, chunk_id, chunk_no, chapter, content_type, hit_score";

    private static final RowMapper<QaHit> MAPPER = (rs, rowNum) -> new QaHit(
            rs.getLong("id"),
            rs.getLong("message_id"),
            rs.getLong("doc_id"),
            rs.getObject("chunk_id") == null ? null : rs.getLong("chunk_id"),
            rs.getObject("chunk_no") == null ? null : rs.getInt("chunk_no"),
            rs.getString("chapter"),
            rs.getObject("content_type") == null ? null : rs.getInt("content_type"),
            rs.getBigDecimal("hit_score"));

    private final NamedParameterJdbcTemplate jdbc;

    public HitRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(QaHit hit) {
        Map<String, Object> params = new HashMap<>();
        params.put("id", hit.id());
        params.put("messageId", hit.messageId());
        params.put("docId", hit.docId());
        params.put("chunkId", hit.chunkId());
        params.put("chunkNo", hit.chunkNo());
        params.put("chapter", hit.chapter() == null ? "" : hit.chapter());
        params.put("contentType", hit.contentType());
        params.put("hitScore", hit.hitScore() == null ? BigDecimal.ZERO : hit.hitScore());
        params.put("now", Timestamp.valueOf(LocalDateTime.now()));
        jdbc.update("INSERT INTO tb_qa_hit (id, message_id, doc_id, chunk_id, chunk_no, chapter, content_type, hit_score, is_deleted, create_time) "
                + "VALUES (:id, :messageId, :docId, :chunkId, :chunkNo, :chapter, :contentType, :hitScore, 0, :now)", params);
    }

    public List<QaHit> findByMessageIds(Collection<Long> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT " + COLUMNS + " FROM tb_qa_hit WHERE is_deleted = 0 AND message_id IN (:ids) ORDER BY id ASC",
                Map.of("ids", messageIds), MAPPER);
    }
}
