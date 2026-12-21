-- 糖护士 AI 慢病智能问答：核心表（对齐《表述文档》4.3.2 与 4.3.2 补丁）
-- H2 兼容模式（MODE=MySQL）；MySQL 部署使用 schema-mysql.sql

CREATE TABLE IF NOT EXISTS tb_consult_session (
    id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    session_title VARCHAR(128),
    last_question VARCHAR(512),
    status TINYINT NOT NULL DEFAULT 1,
    is_deleted TINYINT NOT NULL DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tb_consult_message (
    id BIGINT NOT NULL PRIMARY KEY,
    session_id BIGINT NOT NULL,
    role TINYINT NOT NULL,
    content TEXT NOT NULL,
    cite_docs VARCHAR(512),
    is_deleted TINYINT NOT NULL DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tb_qa_hit (
    id BIGINT NOT NULL PRIMARY KEY,
    message_id BIGINT NOT NULL,
    doc_id BIGINT NOT NULL,
    chunk_id BIGINT,
    chunk_no INT,
    chapter VARCHAR(128),
    content_type TINYINT,
    hit_score DECIMAL(5,4),
    is_deleted TINYINT NOT NULL DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_msg_session ON tb_consult_message(session_id);
CREATE INDEX IF NOT EXISTS idx_hit_message ON tb_qa_hit(message_id);

-- C-4c：反馈统计（MQ 消费端幂等落库）
CREATE TABLE IF NOT EXISTS tb_feedback_stat (
    id BIGINT NOT NULL PRIMARY KEY,
    message_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    score INT NOT NULL,
    comment VARCHAR(512),
    event_time BIGINT NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_feedback_msg_user UNIQUE (message_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_feedback_user ON tb_feedback_stat(user_id);
