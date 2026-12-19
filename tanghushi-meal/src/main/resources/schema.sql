-- meal_db 初始化：菜谱目录（全局）+ 用户维度的计划/采购/库存
-- 用户数据按 user_id 隔离；每个用户一行/多项，API 采用整存整取（事务内先删后插）

CREATE TABLE tb_recipe (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    payload CLOB NOT NULL,
    sort_no INT NOT NULL DEFAULT 0
);

CREATE TABLE tb_meal_plan (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    day_key VARCHAR(8) NOT NULL,
    meal_type VARCHAR(16) NOT NULL,
    recipe_id VARCHAR(64) NOT NULL,
    CONSTRAINT uk_plan_slot UNIQUE (user_id, day_key, meal_type)
);
CREATE INDEX idx_plan_user ON tb_meal_plan (user_id);

CREATE TABLE tb_grocery_item (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    item_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    amount DOUBLE NOT NULL,
    unit VARCHAR(32) NOT NULL,
    aisle VARCHAR(32) NOT NULL,
    checked BOOLEAN NOT NULL DEFAULT FALSE,
    custom_flag BOOLEAN NOT NULL DEFAULT FALSE,
    sort_no INT NOT NULL DEFAULT 0,
    CONSTRAINT uk_grocery_item UNIQUE (user_id, item_id)
);
CREATE INDEX idx_grocery_user ON tb_grocery_item (user_id);

CREATE TABLE tb_pantry_item (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    item_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    stock VARCHAR(8) NOT NULL,
    sort_no INT NOT NULL DEFAULT 0,
    CONSTRAINT uk_pantry_item UNIQUE (user_id, item_id)
);
CREATE INDEX idx_pantry_user ON tb_pantry_item (user_id);
