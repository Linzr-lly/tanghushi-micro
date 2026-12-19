package com.tangnurse.ai.qa.config;

import com.tangnurse.ai.qa.persistence.RecipeRepository;
import com.tangnurse.ai.qa.seed.MealSeed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 启动时幂等灌入全局菜谱目录；失败只告警不阻塞启动。 */
@Component
public class RecipeCatalogInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RecipeCatalogInitializer.class);

    private final RecipeRepository recipeRepository;
    private final MealSeed seed;

    public RecipeCatalogInitializer(RecipeRepository recipeRepository, MealSeed seed) {
        this.recipeRepository = recipeRepository;
        this.seed = seed;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int n = recipeRepository.seedIfEmpty(seed);
            log.info("菜谱目录初始化完成：{} 条（当前共 {} 条）", n, recipeRepository.count());
        } catch (Exception e) {
            log.warn("菜谱目录初始化失败，/recipes 将返回空：{}", e.getMessage());
        }
    }
}
