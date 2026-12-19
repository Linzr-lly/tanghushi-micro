package com.tangnurse.ai.qa.service;

import com.tangnurse.ai.qa.cache.HotAnswerCache;
import com.tangnurse.ai.qa.dto.AskRequest;
import com.tangnurse.ai.qa.dto.AskResponse;
import com.tangnurse.ai.qa.dto.FeedbackRequest;
import com.tangnurse.ai.qa.dto.HistoryResponse;
import com.tangnurse.ai.qa.error.ApiException;
import com.tangnurse.ai.qa.feedback.FeedbackPublisher;
import com.tangnurse.ai.qa.feedback.InMemoryFeedbackPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.ai.dashscope.api-key=test-key",
        "tangnurse.ai.qa.rewrite.enabled=false",
        "tangnurse.ai.qa.answer.mode=extractive"
})
class QaServiceIntegrationTest {

    @Autowired
    private QaService qaService;

    @Autowired
    private FeedbackPublisher feedbackPublisher;

    @Autowired
    private HotAnswerCache hotAnswerCache;

    @BeforeEach
    void resetCache() {
        hotAnswerCache.clear();
    }

    @Test
    void groundedQuestionReturnsExtractiveAnswerWithCites() {
        AskResponse response = qaService.ask(10001L, new AskRequest(null, "早上血糖高能吃粥吗", null, null));

        assertThat(response.sessionId()).isPositive();
        assertThat(response.messageId()).isPositive();
        assertThat(response.answer()).contains("白粥");
        assertThat(response.citeList()).isNotEmpty();
        assertThat(response.citeList().get(0).docId()).isEqualTo(1001L);
        assertThat(response.answerMode()).isEqualTo("extractive");
        assertThat(response.degraded()).isTrue();
        assertThat(response.riskTip()).isNotBlank();
        assertThat(response.confidenceScore()).isBetween(0.45, 1.0);
    }

    @Test
    void unrelatedQuestionFallsBackWithoutCites() {
        AskResponse response = qaService.ask(20001L, new AskRequest(null, "汽车轮胎多久换一次", null, null));

        assertThat(response.answerMode()).isEqualTo("fallback");
        assertThat(response.citeList()).isEmpty();
        assertThat(response.answer()).contains("知识库");
        assertThat(response.degraded()).isTrue();
    }

    @Test
    void repeatedQuestionServedFromHotCacheAfterThreshold() {
        String question = "糖尿病患者早上血糖高时能不能吃粥";
        AskRequest request = new AskRequest(null, question, null, null);

        AskResponse first = qaService.ask(30001L, request);
        AskResponse second = qaService.ask(30002L, request);
        AskResponse third = qaService.ask(30003L, request);

        assertThat(first.answerMode()).isNotEqualTo("cache");
        assertThat(second.answerMode()).isNotEqualTo("cache");
        assertThat(third.answerMode()).isEqualTo("cache");
        assertThat(third.answer()).isEqualTo(first.answer());
        assertThat(third.citeList()).isNotEmpty();
        assertThat(third.sessionId()).isNotEqualTo(second.sessionId());
    }

    @Test
    void historyPageReturnsUserAndAssistantMessages() {
        AskResponse first = qaService.ask(40001L, new AskRequest(null, "早上血糖高能吃粥吗", null, null));
        qaService.ask(40001L, new AskRequest(first.sessionId(), "那燕麦粥可以吗", null, null));

        HistoryResponse history = qaService.history(40001L, first.sessionId(), 1, 10);

        assertThat(history.total()).isEqualTo(4L);
        assertThat(history.records()).hasSize(4);
        assertThat(history.records().get(0).role()).isEqualTo(1);
        assertThat(history.records().get(1).role()).isEqualTo(2);
        assertThat(history.records().get(1).citeList()).isNotEmpty();
        assertThat(history.records().get(1).citeDocs()).isNotEmpty();
        assertThat(history.records().get(1).createTime()).isNotBlank();
    }

    @Test
    void feedbackRecordsEventAndRejectsOtherUser() {
        AskResponse response = qaService.ask(50001L, new AskRequest(null, "糖尿病患者可以吃水果吗", null, null));

        qaService.feedback(50001L, new FeedbackRequest(response.messageId(), -1, "不够具体"));

        InMemoryFeedbackPublisher publisher = (InMemoryFeedbackPublisher) feedbackPublisher;
        assertThat(publisher.events())
                .anyMatch(event -> event.messageId() == response.messageId() && event.score() == -1
                        && "不够具体".equals(event.comment()));
        assertThat(publisher.downCount()).isGreaterThanOrEqualTo(1);

        assertThatThrownBy(() -> qaService.feedback(50002L, new FeedbackRequest(response.messageId(), 1, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("无权");
    }

    @Test
    void sessionOwnershipIsEnforced() {
        AskResponse response = qaService.ask(60001L, new AskRequest(null, "糖尿病患者可以吃水果吗", null, null));

        assertThatThrownBy(() -> qaService.ask(60002L, new AskRequest(response.sessionId(), "继续问", null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("无权");
    }

    @Test
    void blankQuestionIsRejected() {
        assertThatThrownBy(() -> qaService.ask(70001L, new AskRequest(null, "   ", null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("question");
    }

    @Test
    void historyOfUnknownSessionIsNotFound() {
        assertThatThrownBy(() -> qaService.history(80001L, 999999999L, 1, 10))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("会话不存在");
    }

    @Test
    void feedbackOnUserMessageIsRejected() {
        AskResponse response = qaService.ask(90001L, new AskRequest(null, "早上血糖高能吃粥吗", null, null));
        HistoryResponse history = qaService.history(90001L, response.sessionId(), 1, 10);
        long userMessageId = history.records().stream()
                .filter(m -> m.role() == 1)
                .map(HistoryResponse.MessageItem::messageId)
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> qaService.feedback(90001L, new FeedbackRequest(userMessageId, 1, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("助手回答");
    }
}
