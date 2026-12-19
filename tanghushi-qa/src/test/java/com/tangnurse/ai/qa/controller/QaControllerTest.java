package com.tangnurse.ai.qa.controller;

import com.jayway.jsonpath.JsonPath;
import com.tangnurse.ai.qa.cache.HotAnswerCache;
import com.tangnurse.ai.qa.dto.AskRequest;
import com.tangnurse.ai.qa.error.GlobalExceptionHandler;
import com.tangnurse.ai.qa.security.CurrentUser;
import com.tangnurse.ai.qa.service.QaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.ai.dashscope.api-key=test-key",
        "tangnurse.ai.qa.rewrite.enabled=false",
        "tangnurse.ai.qa.answer.mode=extractive"
})
class QaControllerTest {

    @Autowired
    private QaService qaService;

    @Autowired
    private HotAnswerCache hotAnswerCache;

    private final AtomicLong userId = new AtomicLong(11001L);
    private CurrentUser currentUser;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        hotAnswerCache.clear();
        currentUser = () -> userId.get();
        mockMvc = MockMvcBuilders.standaloneSetup(new QaController(qaService, currentUser))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void askReturnsAnswerWithCites() throws Exception {
        userId.set(11001L);
        mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"早上血糖高能吃粥吗\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.sessionId").isNumber())
                .andExpect(jsonPath("$.answer").isNotEmpty())
                .andExpect(jsonPath("$.citeList[0].docId").value(1001))
                .andExpect(jsonPath("$.riskTip").isNotEmpty())
                .andExpect(jsonPath("$.answerMode").value("extractive"));
    }

    @Test
    void blankQuestionReturns400() throws Exception {
        userId.set(11002L);
        mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void invalidFeedbackScoreReturns400() throws Exception {
        userId.set(11003L);
        mockMvc.perform(post("/api/v1/ai/qa/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messageId\":1,\"score\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void historyAndFeedbackEndpointsWork() throws Exception {
        userId.set(11004L);
        MvcResult askResult = mockMvc.perform(post("/api/v1/ai/qa/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"早上血糖高能吃粥吗\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String body = askResult.getResponse().getContentAsString();
        Number sessionId = JsonPath.read(body, "$.sessionId");
        Number messageId = JsonPath.read(body, "$.messageId");

        mockMvc.perform(get("/api/v1/ai/qa/message/" + sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.records[1].role").value(2))
                .andExpect(jsonPath("$.records[1].citeList[0].docId").value(1001));

        mockMvc.perform(post("/api/v1/ai/qa/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messageId\":" + messageId + ",\"score\":1,\"comment\":\"有用\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
    }

    @Test
    void streamWritesServerSentEvents() throws Exception {
        userId.set(11005L);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new QaController(qaService, currentUser)
                .ask(new AskRequest(null, "早上血糖高能吃粥吗", null, true), response);

        assertThat(response.getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        String sse = response.getContentAsString();
        assertThat(sse).contains("data: ").contains("\"type\":\"delta\"").contains("\"type\":\"done\"");
    }
}
