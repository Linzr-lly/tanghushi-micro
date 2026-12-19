-- 认证服务用户表（H2 兼容模式，dev/test 用）；prod 用 db/migration/V1__init.sql
CREATE TABLE IF NOT EXISTS tb_app_user (
    id            BIGINT NOT NULL PRIMARY KEY,
    username      VARCHAR(64) NOT NULL,
    password_hash VARCHAR(128) NOT NULL,
    display_name  VARCHAR(64),
    status        TINYINT NOT NULL DEFAULT 1,
    create_time   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_app_user_username ON tb_app_user(username);
