package com.tangnurse.ai.qa.seed;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;

/**
 * 餐食种子数据：从前端 mealSeed.ts 导出的 meal-seed.json 加载。
 * 全局菜谱目录 + 新用户首次访问的默认计划/采购/库存。
 */
@Component
public class MealSeed {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JsonNode root;

    public MealSeed() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("data/meal-seed.json")) {
            if (in == null) {
                throw new IllegalStateException("缺少 classpath:data/meal-seed.json");
            }
            this.root = MAPPER.readTree(in);
        } catch (Exception e) {
            throw new IllegalStateException("加载餐食种子失败", e);
        }
    }

    public JsonNode recipes() {
        return root.path("recipes");
    }

    public JsonNode initialPlan() {
        return root.path("initialPlan");
    }

    public JsonNode seedGroceries() {
        return root.path("seedGroceries");
    }

    public JsonNode initialPantry() {
        return root.path("initialPantry");
    }
}
