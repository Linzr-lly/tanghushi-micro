package com.tangnurse.ai.qa.security;

import com.jayway.jsonpath.JsonPath;
import com.tangnurse.ai.qa.cache.HotAnswerCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * qa-service 侧鉴权：本地用共享密钥校验 JWT（B2-1），登录/签发已迁至 auth-service。
 * 这里用 JwtService 自行签 token 模拟 auth 签发的令牌，验证校验链与越权治理。
 */
@SpringBootTest(properties = {
        "spring.ai.dashscope.api-key=test-key",
        "tangnurse.ai.qa.rewrite.enabled=false",
        "tangnurse.ai.qa.answer.mode=extractive"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private HotAnswerCache hotAnswerCache;

    @BeforeEach
    void resetCache() {
        hotAnswerCache.clear();
    }

    @Test
    void noTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"早上血糖高能吃粥吗\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void invalidTokenReturns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .header("Authorization", "Bearer not-a-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"血糖\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedSignatureReturns401() throws Exception {
        String token = jwtService.issue(3001L, "demo");
        String tampered = token.substring(0, token.lastIndexOf('.')) + ".AAAA";
        mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .header("Authorization", "Bearer " + tampered)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"血糖\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenCanAsk() throws Exception {
        String token = jwtService.issue(3002L, "alice");
        mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"早上血糖高能吃粥吗\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citeList[0].docId").value(1001));
    }

    @Test
    void crossUserSessionIsForbidden() throws Exception {
        MvcResult asked = mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .header("Authorization", "Bearer " + jwtService.issue(4001L, "alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"早上血糖高能吃粥吗\"}"))
                .andExpect(status().isOk())
                .andReturn();
        Number sessionId = JsonPath.read(asked.getResponse().getContentAsString(), "$.sessionId");

        mockMvc.perform(get("/api/v1/ai/qa/message/" + sessionId)
                        .header("Authorization", "Bearer " + jwtService.issue(4002L, "bob")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void corsPreflightAndHealthArePublic() throws Exception {
        mockMvc.perform(options("/api/v1/ai/qa/ask")
                        .header("Origin", "http://localhost:4173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4173"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }
}
