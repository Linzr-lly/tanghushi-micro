package com.tangnurse.ai.qa;

import com.tangnurse.ai.qa.cache.HotAnswerCache;
import com.tangnurse.ai.qa.cache.InMemoryHotAnswerCache;
import com.tangnurse.ai.qa.context.InMemorySessionContextStore;
import com.tangnurse.ai.qa.context.SessionContextStore;
import com.tangnurse.ai.qa.feedback.FeedbackPublisher;
import com.tangnurse.ai.qa.feedback.InMemoryFeedbackPublisher;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import com.tangnurse.ai.qa.retriever.RemoteKnowledgeRetriever;
import com.tangnurse.ai.qa.service.QaDecision;
import com.tangnurse.ai.qa.service.QaGuardService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.ai.dashscope.api-key=test-key",
        "tangnurse.ai.qa.rewrite.enabled=false",
        "tangnurse.ai.qa.answer.mode=extractive"
})
class TanghushiAiApplicationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private QaGuardService qaGuardService;

    @Test
    void contextLoadsWithInMemoryInfrastructure() {
        assertThat(context.getBean(KnowledgeRetriever.class)).isInstanceOf(RemoteKnowledgeRetriever.class);
        assertThat(context.getBean(SessionContextStore.class)).isInstanceOf(InMemorySessionContextStore.class);
        assertThat(context.getBean(HotAnswerCache.class)).isInstanceOf(InMemoryHotAnswerCache.class);
        assertThat(context.getBean(FeedbackPublisher.class)).isInstanceOf(InMemoryFeedbackPublisher.class);
    }

    @Test
    void groundedQuestionIsAllowedByDefaultRetriever() {
        QaDecision decision = qaGuardService.decide("早上血糖高能吃粥吗");

        assertThat(decision.answerAllowed()).isTrue();
        assertThat(decision.chunks()).isNotEmpty();
        assertThat(decision.confidence().score()).isGreaterThanOrEqualTo(0.45);
        assertThat(decision.confidence().fallback()).isFalse();
    }

    @Test
    void unrelatedQuestionFallsBack() {
        QaDecision decision = qaGuardService.decide("汽车轮胎多久换一次");

        assertThat(decision.answerAllowed()).isFalse();
        assertThat(decision.fallbackAnswer()).contains("知识库");
        assertThat(decision.confidence().fallback()).isTrue();
    }
}
