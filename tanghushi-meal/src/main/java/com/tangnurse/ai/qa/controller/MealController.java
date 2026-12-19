package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.security.CurrentUser;
import com.tangnurse.ai.qa.service.MealService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * 餐食入口（meal-service 独占）：菜谱目录 + 用户维度的计划/采购/库存整存整取。
 * 用户身份由 JWT 决定，跨用户数据不可见。
 */
@RestController
@RequestMapping("/api/v1/meal")
public class MealController {

    private final MealService mealService;
    private final CurrentUser currentUser;

    public MealController(MealService mealService, CurrentUser currentUser) {
        this.mealService = mealService;
        this.currentUser = currentUser;
    }

    @GetMapping("/state")
    public MealService.MealState state() {
        return mealService.state(currentUser.userId());
    }

    @GetMapping("/recipes")
    public List<JsonNode> recipes() {
        return mealService.recipes();
    }

    @PutMapping("/plan")
    public ResponseEntity<Map<String, Object>> savePlan(@RequestBody List<JsonNode> slots) {
        mealService.savePlan(currentUser.userId(), slots);
        return ResponseEntity.ok(Map.of("ok", true, "count", slots.size()));
    }

    @PutMapping("/groceries")
    public ResponseEntity<Map<String, Object>> saveGroceries(@RequestBody List<JsonNode> items) {
        mealService.saveGroceries(currentUser.userId(), items);
        return ResponseEntity.ok(Map.of("ok", true, "count", items.size()));
    }

    @PutMapping("/pantry")
    public ResponseEntity<Map<String, Object>> savePantry(@RequestBody List<JsonNode> items) {
        mealService.savePantry(currentUser.userId(), items);
        return ResponseEntity.ok(Map.of("ok", true, "count", items.size()));
    }
}
