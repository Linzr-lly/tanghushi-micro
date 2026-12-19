package com.tangnurse.ai.qa.persistence;

import com.tangnurse.ai.qa.seed.MealSeed;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/** 菜谱目录（全局共享，不按用户隔离）：整条 JSON 存 payload，启动时幂等灌入种子。 */
@Repository
public class RecipeRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JdbcTemplate jdbc;

    public RecipeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 启动时把种子菜谱幂等写入（id 冲突则更新），返回写入条数。 */
    public int seedIfEmpty(MealSeed seed) {
        int written = 0;
        for (JsonNode recipe : seed.recipes()) {
            String id = recipe.path("id").asText();
            if (id.isEmpty()) {
                continue;
            }
            String name = recipe.path("name").asText();
            String payload = MAPPER.writeValueAsString(recipe);
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM tb_recipe WHERE id = ?", Integer.class, id);
            if (count != null && count > 0) {
                jdbc.update("UPDATE tb_recipe SET name = ?, payload = ? WHERE id = ?", name, payload, id);
            } else {
                jdbc.update("INSERT INTO tb_recipe (id, name, payload, sort_no) VALUES (?, ?, ?, ?)",
                        id, name, payload, written);
            }
            written++;
        }
        return written;
    }

    /** 按 sort_no 顺序返回全部菜谱 payload。 */
    public List<JsonNode> findAll() {
        List<JsonNode> out = new ArrayList<>();
        jdbc.query("SELECT payload FROM tb_recipe ORDER BY sort_no, id",
                (RowCallbackHandler) rs -> out.add(MAPPER.readTree(rs.getString("payload"))));
        return out;
    }

    public long count() {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM tb_recipe", Long.class);
        return n == null ? 0L : n;
    }
}
