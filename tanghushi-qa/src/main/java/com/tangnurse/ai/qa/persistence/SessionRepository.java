package com.tangnurse.ai.qa.persistence;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class SessionRepository {

    private static final String COLUMNS =
            "id, user_id, session_title, last_question, status, create_time, update_time";

    private static final RowMapper<ConsultSession> MAPPER = (rs, rowNum) -> new ConsultSession(
            rs.getLong("id"),
            rs.getLong("user_id"),
            rs.getString("session_title"),
            rs.getString("last_question"),
            rs.getInt("status"),
            toLocal(rs.getTimestamp("create_time")),
            toLocal(rs.getTimestamp("update_time")));

    private final NamedParameterJdbcTemplate jdbc;

    public SessionRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(ConsultSession session) {
        jdbc.update("INSERT INTO tb_consult_session (id, user_id, session_title, last_question, status, is_deleted, create_time, update_time) "
                        + "VALUES (:id, :userId, :title, :lastQuestion, :status, 0, :now, :now)",
                Map.of("id", session.id(),
                        "userId", session.userId(),
                        "title", session.sessionTitle() == null ? "" : session.sessionTitle(),
                        "lastQuestion", session.lastQuestion() == null ? "" : session.lastQuestion(),
                        "status", session.status(),
                        "now", Timestamp.valueOf(session.createTime())));
    }

    public Optional<ConsultSession> findById(long id) {
        List<ConsultSession> list = jdbc.query(
                "SELECT " + COLUMNS + " FROM tb_consult_session WHERE id = :id AND is_deleted = 0",
                Map.of("id", id), MAPPER);
        return list.stream().findFirst();
    }

    public void updateLastQuestion(long id, String lastQuestion) {
        String truncated = lastQuestion == null ? "" : (lastQuestion.length() <= 512 ? lastQuestion : lastQuestion.substring(0, 512));
        jdbc.update("UPDATE tb_consult_session SET last_question = :lastQuestion, update_time = :now WHERE id = :id AND is_deleted = 0",
                Map.of("id", id, "lastQuestion", truncated, "now", Timestamp.valueOf(LocalDateTime.now())));
    }

    private static LocalDateTime toLocal(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }
}
