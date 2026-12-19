package com.tangnurse.ai.qa.persistence;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class MessageRepository {

    private static final String COLUMNS = "id, session_id, role, content, cite_docs, create_time";

    private static final RowMapper<ConsultMessage> MAPPER = (rs, rowNum) -> new ConsultMessage(
            rs.getLong("id"),
            rs.getLong("session_id"),
            rs.getInt("role"),
            rs.getString("content"),
            rs.getString("cite_docs"),
            rs.getTimestamp("create_time") == null ? null : rs.getTimestamp("create_time").toLocalDateTime());

    private final NamedParameterJdbcTemplate jdbc;

    public MessageRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(ConsultMessage message) {
        jdbc.update("INSERT INTO tb_consult_message (id, session_id, role, content, cite_docs, is_deleted, create_time) "
                        + "VALUES (:id, :sessionId, :role, :content, :citeDocs, 0, :now)",
                Map.of("id", message.id(),
                        "sessionId", message.sessionId(),
                        "role", message.role(),
                        "content", message.content() == null ? "" : message.content(),
                        "citeDocs", message.citeDocs() == null ? "" : message.citeDocs(),
                        "now", Timestamp.valueOf(message.createTime())));
    }

    public Optional<ConsultMessage> findById(long id) {
        List<ConsultMessage> list = jdbc.query(
                "SELECT " + COLUMNS + " FROM tb_consult_message WHERE id = :id AND is_deleted = 0",
                Map.of("id", id), MAPPER);
        return list.stream().findFirst();
    }

    public long countBySession(long sessionId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tb_consult_message WHERE session_id = :sessionId AND is_deleted = 0",
                Map.of("sessionId", sessionId), Long.class);
        return count == null ? 0L : count;
    }

    public List<ConsultMessage> page(long sessionId, int offset, int limit) {
        return jdbc.query("SELECT " + COLUMNS + " FROM tb_consult_message "
                        + "WHERE session_id = :sessionId AND is_deleted = 0 "
                        + "ORDER BY create_time ASC, id ASC LIMIT :limit OFFSET :offset",
                Map.of("sessionId", sessionId, "limit", limit, "offset", offset), MAPPER);
    }
}
