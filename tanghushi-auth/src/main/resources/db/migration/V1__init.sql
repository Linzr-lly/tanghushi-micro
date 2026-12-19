-- 糖护士认证服务：用户表（MySQL 8.x）；由 Flyway 在 prod profile 执行
CREATE TABLE IF NOT EXISTS tb_app_user (
    id            BIGINT NOT NULL COMMENT '主键',
    username      VARCHAR(64) NOT NULL COMMENT '登录用户名',
    password_hash VARCHAR(128) NOT NULL COMMENT 'BCrypt 密码哈希',
    display_name  VARCHAR(64) DEFAULT NULL COMMENT '展示名',
    status        TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1 启用',
    create_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='应用用户表';
