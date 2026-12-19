package com.tangnurse.ai.qa.service;

import com.tangnurse.ai.qa.confidence.ConfidenceEvaluator;
import com.tangnurse.ai.qa.confidence.ConfidenceResult;
import com.tangnurse.ai.qa.confidence.FallbackAnswerFactory;
import com.tangnurse.ai.qa.confidence.RiskClassifier;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.retriever.KnowledgeRetriever;
import com.tangnurse.ai.qa.rewrite.QueryRewriter;
import com.tangnurse.ai.qa.rewrite.RewriteResult;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 问答闸门：问句改写 → 混合召回 → 置信度评估 → 放行或兜底。
 * 调用方拿到 answerAllowed=true 后，用 rewrite.rewritten()/keywords 组装 Prompt 并生成回答。
 */
@Service
public class QaGuardService {

    private final QueryRewriter queryRewriter;
    private final KnowledgeRetriever knowledgeRetriever;
    private final ConfidenceEvaluator confidenceEvaluator;
    private final FallbackAnswerFactory fallbackAnswerFactory;

    public QaGuardService(QueryRewriter queryRewriter,
                          KnowledgeRetriever knowledgeRetriever,
                          ConfidenceEvaluator confidenceEvaluator,
                          FallbackAnswerFactory fallbackAnswerFactory) {
        this.queryRewriter = queryRewriter;
        this.knowledgeRetriever = knowledgeRetriever;
        this.confidenceEvaluator = confidenceEvaluator;
        this.fallbackAnswerFactory = fallbackAnswerFactory;
    }

    public QaDecision decide(String question) {
        RewriteResult rewrite = queryRewriter.rewrite(question);
        boolean highRisk = RiskClassifier.isHighRisk(question);
        List<RetrievedChunk> chunks = knowledgeRetriever.retrieve(question, rewrite.rewritten(), rewrite.keywords());
        ConfidenceResult confidence = confidenceEvaluator.evaluate(question, rewrite.keywords(), chunks);
        boolean answerAllowed = !confidence.fallback();
        String fallbackAnswer = answerAllowed ? null : fallbackAnswerFactory.build(highRisk);
        return new QaDecision(rewrite, highRisk, chunks, confidence, answerAllowed, fallbackAnswer,
                FallbackAnswerFactory.RISK_TIP);
    }
}
