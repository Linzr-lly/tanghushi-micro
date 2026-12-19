package com.tangnurse.ai.qa.service;

import com.tangnurse.ai.qa.persistence.RecipeRepository;
import com.tangnurse.ai.qa.persistence.UserMealRepository;
import com.tangnurse.ai.qa.seed.MealSeed;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.List;

/** 餐食编排：菜谱目录 + 用户维度数据的首次播种与整存整取。 */
@Service
public class MealService {

    public record MealState(List<JsonNode> recipes, List<JsonNode> plan,
                            List<JsonNode> groceries, List<JsonNode> pantry) {
    }

    private final RecipeRepository recipeRepository;
    private final UserMealRepository userRepository;
    private final MealSeed seed;
    private final boolean seedOnFirstVisit;

    public MealService(RecipeRepository recipeRepository,
                       UserMealRepository userRepository,
                       MealSeed seed,
                       @Value("${tangnurse.meal.seed-on-first-visit:true}") boolean seedOnFirstVisit) {
        this.recipeRepository = recipeRepository;
        this.userRepository = userRepository;
        this.seed = seed;
        this.seedOnFirstVisit = seedOnFirstVisit;
    }

    /** 首次访问：按种子初始化该用户的三份数据（幂等，非首次不动）。 */
    private void ensureSeeded(long userId) {
        if (seedOnFirstVisit && !userRepository.hasAnyData(userId)) {
            userRepository.replacePlan(userId, toList(seed.initialPlan()));
            userRepository.replaceGroceries(userId, toList(seed.seedGroceries()));
            userRepository.replacePantry(userId, toList(seed.initialPantry()));
        }
    }

    public MealState state(long userId) {
        ensureSeeded(userId);
        return new MealState(
                recipeRepository.findAll(),
                userRepository.findPlan(userId),
                userRepository.findGroceries(userId),
                userRepository.findPantry(userId));
    }

    public List<JsonNode> recipes() {
        return recipeRepository.findAll();
    }

    public void savePlan(long userId, List<JsonNode> slots) {
        userRepository.replacePlan(userId, slots);
    }

    public void saveGroceries(long userId, List<JsonNode> items) {
        userRepository.replaceGroceries(userId, items);
    }

    public void savePantry(long userId, List<JsonNode> items) {
        userRepository.replacePantry(userId, items);
    }

    private static List<JsonNode> toList(JsonNode array) {
        List<JsonNode> out = new java.util.ArrayList<>();
        array.forEach(out::add);
        return out;
    }
}
