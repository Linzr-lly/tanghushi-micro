package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** C-1 跨服务契约：qa 侧 RestClient 与 knowledge 侧 Controller 共用同一份请求/响应结构。 */
@SpringBootTest(properties = {"tangnurse.ai.qa.retrieval.mode=memory"})
class KnowledgeRetrieverControllerTest {

    @Autowired
    private KnowledgeRetrieverController controller;

    @Test
    void retrieveContract() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(post("/internal/v1/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originalQuestion\":\"早上血糖高能吃粥吗\","
                                + "\"rewrittenQuestion\":\"血糖 粥 早餐\","
                                + "\"keywords\":[\"血糖\",\"粥\"],\"topK\":8}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].chunkId").value(1001001))
                .andExpect(jsonPath("$[0].docId").value(1001))
                .andExpect(jsonPath("$[0].content").exists())
                .andExpect(jsonPath("$[0].semanticScore").isNumber());
    }
}
