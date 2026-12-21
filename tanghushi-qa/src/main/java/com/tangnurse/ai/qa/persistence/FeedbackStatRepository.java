package com.tangnurse.ai.qa.persistence;

import com.tangnurse.ai.qa.feedback.FeedbackEvent;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * C-4c：反馈统计落库。
 * 幂等：(message_id, user_id) 唯一索引 + INSERT ... WHERE NOT EXISTS，
 * H2（dev）与 MySQL（prod）均支持，重复投递返回 0 行不抛异常。
 */
@Repository
public class FeedbackStatRepository {

    private static final String INSERT_IDEMPOTENT =
            "INSERT INTO tb_feedback_stat (id, message_id, user_id, score, comment, event_time) "
                    + "SELECT :id, :messageId, :userId, :score, :comment, :eventTime "
                    + "WHERE NOT EXISTS (SELECT 1 FROM tb_feedback_stat WHERE message_id = :messageId AND user_id = :userId)";

    private final NamedParameterJdbcTemplate jdbc;

    public FeedbackStatRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return 1 表示新插入，0 表示已存在（幂等命中） */
    public int insertIfAbsent(long id, FeedbackEvent event) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("messageId", event.messageId())
                .addValue("userId", event.userId())
                .addValue("score", event.score())
                .addValue("comment", event.comment())
                .addValue("eventTime", event.timestamp());
        return jdbc.update(INSERT_IDEMPOTENT, params);
    }

    public int countByMessageAndUser(long messageId, long userId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tb_feedback_stat WHERE message_id = :messageId AND user_id = :userId",
                new MapSqlParameterSource()
                        .addValue("messageId", messageId)
                        .addValue("userId", userId),
                Integer.class);
        return n == null ? 0 : n;
    }
}
