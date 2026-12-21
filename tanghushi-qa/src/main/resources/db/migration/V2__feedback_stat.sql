-- C-4c：反馈统计表（RabbitMQ 消费端幂等落库）
-- 幂等键 (message_id, user_id) + 唯一索引，重复投递不产生重复记录
CREATE TABLE IF NOT EXISTS tb_feedback_stat (
    id BIGINT NOT NULL COMMENT '主键，雪花 ID',
    message_id BIGINT NOT NULL COMMENT '被反馈的助手消息 ID',
    user_id BIGINT NOT NULL COMMENT '反馈用户 ID',
    score INT NOT NULL COMMENT '评分：1 点赞，-1 点踩，0 取消',
    comment VARCHAR(512) DEFAULT NULL COMMENT '反馈评论',
    event_time BIGINT NOT NULL COMMENT '事件时间戳',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_feedback_msg_user (message_id, user_id),
    KEY idx_feedback_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='反馈统计表';
