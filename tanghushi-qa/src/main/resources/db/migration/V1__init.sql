-- 糖护士 AI 慢病智能问答：初始表结构（MySQL 8.x）
-- 对齐《表述文档》4.3.2；由 Flyway 在 prod profile 自动执行
-- 需先建库：CREATE DATABASE tanghushi_ai DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS tb_consult_session (
    id BIGINT NOT NULL COMMENT '主键，雪花 ID',
    user_id BIGINT NOT NULL COMMENT '用户健康档案 ID',
    session_title VARCHAR(128) DEFAULT NULL COMMENT '会话标题，取首条问题摘要',
    last_question VARCHAR(512) DEFAULT NULL COMMENT '最近一次提问',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '会话状态：1 进行中，2 已结束',
    is_deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_session_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='咨询会话表';

CREATE TABLE IF NOT EXISTS tb_consult_message (
    id BIGINT NOT NULL COMMENT '主键，雪花 ID',
    session_id BIGINT NOT NULL COMMENT '所属会话 ID',
    role TINYINT NOT NULL COMMENT '角色：1 用户，2 助手',
    content TEXT NOT NULL COMMENT '消息正文',
    cite_docs VARCHAR(512) DEFAULT NULL COMMENT '引用资料 ID 列表，逗号分隔',
    is_deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_msg_session (session_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='咨询消息表';

CREATE TABLE IF NOT EXISTS tb_qa_hit (
    id BIGINT NOT NULL COMMENT '主键，雪花 ID',
    message_id BIGINT NOT NULL COMMENT '助手消息 ID',
    doc_id BIGINT NOT NULL COMMENT '知识资料 ID',
    chunk_id BIGINT DEFAULT NULL COMMENT '知识分块 ID',
    chunk_no INT DEFAULT NULL COMMENT '命中资料的分块序号',
    chapter VARCHAR(128) DEFAULT NULL COMMENT '命中分块所属章节标题',
    content_type TINYINT DEFAULT NULL COMMENT '内容类型：1 定义，2 症状，3 治疗，4 用药，5 病例',
    hit_score DECIMAL(5,4) DEFAULT NULL COMMENT '命中相关度/精排得分',
    is_deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_hit_message (message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识命中表';
