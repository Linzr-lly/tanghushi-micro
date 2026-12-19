package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** meal-service 集成测试：首次播种、整存整取、用户隔离、401。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MealControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private String alice;
    private String bob;

    @BeforeEach
    void setup() {
        jdbc.update("DELETE FROM tb_meal_plan");
        jdbc.update("DELETE FROM tb_grocery_item");
        jdbc.update("DELETE FROM tb_pantry_item");
        alice = "Bearer " + jwtService.issue(5001L, "alice");
        bob = "Bearer " + jwtService.issue(5002L, "bob");
    }

    @Test
    void stateWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/meal/state")).andExpect(status().isUnauthorized());
    }

    @Test
    void firstVisitSeedsPlanGroceriesPantry() throws Exception {
        mockMvc.perform(get("/api/v1/meal/state").header("Authorization", alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipes.length()").value(6))
                .andExpect(jsonPath("$.plan.length()").value(21))
                .andExpect(jsonPath("$.groceries.length()").value(39))
                .andExpect(jsonPath("$.pantry.length()").value(7));
    }

    @Test
    void replacePlanIsIdempotent() throws Exception {
        String body = "[{\"day\":\"mon\",\"meal\":\"breakfast\",\"recipeId\":\"oats\"}]";
        mockMvc.perform(put("/api/v1/meal/plan").header("Authorization", alice)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
        mockMvc.perform(get("/api/v1/meal/state").header("Authorization", alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan.length()").value(1))
                .andExpect(jsonPath("$.plan[0].recipeId").value("oats"));
    }

    @Test
    void usersAreIsolated() throws Exception {
        // alice 存一条采购项
        mockMvc.perform(put("/api/v1/meal/groceries").header("Authorization", alice)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"id\":\"x\",\"name\":\"私有食材\",\"amount\":1,\"unit\":\"份\","
                                + "\"aisle\":\"pantry\",\"checked\":false,\"custom\":true}]"))
                .andExpect(status().isOk());
        // bob 首次访问拿的是自己的种子，看不到 alice 的私有项
        mockMvc.perform(get("/api/v1/meal/state").header("Authorization", bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groceries.length()").value(39));
    }

    @Test
    void replacePantryAndRecipes() throws Exception {
        mockMvc.perform(put("/api/v1/meal/pantry").header("Authorization", alice)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"id\":\"pa1\",\"name\":\"橄榄油\",\"stock\":\"low\"}]"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));
        mockMvc.perform(get("/api/v1/meal/recipes").header("Authorization", alice))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").isNotEmpty());
    }
}
