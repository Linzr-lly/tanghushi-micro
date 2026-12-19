package com.tangnurse.ai.qa.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户维度餐食数据：七天计划 / 采购清单 / 库存。
 * 每个用户一行/多项，API 采用整存整取（replaceAll 事务内先删后插），保证幂等覆盖。
 */
@Repository
public class UserMealRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JdbcTemplate jdbc;

    public UserMealRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------- 七天计划 ----------

    public List<JsonNode> findPlan(long userId) {
        List<JsonNode> out = new ArrayList<>();
        jdbc.query("SELECT day_key, meal_type, recipe_id FROM tb_meal_plan WHERE user_id = ? "
                        + "ORDER BY CASE day_key WHEN 'mon' THEN 1 WHEN 'tue' THEN 2 WHEN 'wed' THEN 3 "
                        + "WHEN 'thu' THEN 4 WHEN 'fri' THEN 5 WHEN 'sat' THEN 6 ELSE 7 END, "
                        + "CASE meal_type WHEN 'breakfast' THEN 1 WHEN 'lunch' THEN 2 ELSE 3 END",
                rs -> {
                    ObjectNode node = MAPPER.createObjectNode();
                    node.put("day", rs.getString("day_key"));
                    node.put("meal", rs.getString("meal_type"));
                    node.put("recipeId", rs.getString("recipe_id"));
                    out.add(node);
                }, userId);
        return out;
    }

    @Transactional
    public void replacePlan(long userId, List<JsonNode> slots) {
        jdbc.update("DELETE FROM tb_meal_plan WHERE user_id = ?", userId);
        for (JsonNode slot : slots) {
            jdbc.update("INSERT INTO tb_meal_plan (user_id, day_key, meal_type, recipe_id) VALUES (?, ?, ?, ?)",
                    userId,
                    slot.path("day").asText(),
                    slot.path("meal").asText(),
                    slot.path("recipeId").asText());
        }
    }

    // ---------- 采购清单 ----------

    public List<JsonNode> findGroceries(long userId) {
        List<JsonNode> out = new ArrayList<>();
        jdbc.query("SELECT item_id, name, amount, unit, aisle, checked, custom_flag "
                        + "FROM tb_grocery_item WHERE user_id = ? ORDER BY sort_no, id",
                rs -> {
                    ObjectNode node = MAPPER.createObjectNode();
                    node.put("id", rs.getString("item_id"));
                    node.put("name", rs.getString("name"));
                    node.put("amount", rs.getDouble("amount"));
                    node.put("unit", rs.getString("unit"));
                    node.put("aisle", rs.getString("aisle"));
                    node.put("checked", rs.getBoolean("checked"));
                    node.put("custom", rs.getBoolean("custom_flag"));
                    out.add(node);
                }, userId);
        return out;
    }

    @Transactional
    public void replaceGroceries(long userId, List<JsonNode> items) {
        jdbc.update("DELETE FROM tb_grocery_item WHERE user_id = ?", userId);
        int i = 0;
        for (JsonNode item : items) {
            jdbc.update("INSERT INTO tb_grocery_item "
                            + "(user_id, item_id, name, amount, unit, aisle, checked, custom_flag, sort_no) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    userId,
                    item.path("id").asText(),
                    item.path("name").asText(),
                    item.path("amount").asDouble(0.0),
                    item.path("unit").asText(),
                    item.path("aisle").asText(),
                    item.path("checked").asBoolean(false),
                    item.path("custom").asBoolean(false),
                    i++);
        }
    }

    // ---------- 库存 ----------

    public List<JsonNode> findPantry(long userId) {
        List<JsonNode> out = new ArrayList<>();
        jdbc.query("SELECT item_id, name, stock FROM tb_pantry_item WHERE user_id = ? ORDER BY sort_no, id",
                rs -> {
                    ObjectNode node = MAPPER.createObjectNode();
                    node.put("id", rs.getString("item_id"));
                    node.put("name", rs.getString("name"));
                    node.put("stock", rs.getString("stock"));
                    out.add(node);
                }, userId);
        return out;
    }

    @Transactional
    public void replacePantry(long userId, List<JsonNode> items) {
        jdbc.update("DELETE FROM tb_pantry_item WHERE user_id = ?", userId);
        int i = 0;
        for (JsonNode item : items) {
            jdbc.update("INSERT INTO tb_pantry_item (user_id, item_id, name, stock, sort_no) "
                            + "VALUES (?, ?, ?, ?, ?)",
                    userId,
                    item.path("id").asText(),
                    item.path("name").asText(),
                    item.path("stock").asText(),
                    i++);
        }
    }

    /** 该用户是否已有任意餐食数据（决定是否首次访问播种）。 */
    public boolean hasAnyData(long userId) {
        Long count = jdbc.queryForObject(
                "SELECT (SELECT COUNT(*) FROM tb_meal_plan WHERE user_id = ?) "
                        + "+ (SELECT COUNT(*) FROM tb_grocery_item WHERE user_id = ?) "
                        + "+ (SELECT COUNT(*) FROM tb_pantry_item WHERE user_id = ?)",
                Long.class, userId, userId, userId);
        return count != null && count > 0;
    }
}
