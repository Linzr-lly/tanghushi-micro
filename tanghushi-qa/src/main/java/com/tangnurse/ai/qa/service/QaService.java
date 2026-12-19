package com.tangnurse.ai.qa.service;

import com.tangnurse.ai.qa.answer.AnswerGenerator;
import com.tangnurse.ai.qa.answer.AnswerRequest;
import com.tangnurse.ai.qa.answer.CitationChecker;
import com.tangnurse.ai.qa.answer.ExtractiveAnswerGenerator;
import com.tangnurse.ai.qa.answer.GeneratedAnswer;
import com.tangnurse.ai.qa.cache.CachedAnswer;
import com.tangnurse.ai.qa.cache.HotAnswerCache;
import com.tangnurse.ai.qa.confidence.FallbackAnswerFactory;
import com.tangnurse.ai.qa.config.QaRuntimeProperties;
import com.tangnurse.ai.qa.context.SessionContextStore;
import com.tangnurse.ai.qa.context.Turn;
import com.tangnurse.ai.qa.dto.AskRequest;
import com.tangnurse.ai.qa.dto.AskResponse;
import com.tangnurse.ai.qa.dto.FeedbackRequest;
import com.tangnurse.ai.qa.dto.HistoryResponse;
import com.tangnurse.ai.qa.error.ApiException;
import com.tangnurse.ai.qa.feedback.FeedbackEvent;
import com.tangnurse.ai.qa.feedback.FeedbackPublisher;
import com.tangnurse.ai.qa.model.CiteItem;
import com.tangnurse.ai.qa.model.RetrievedChunk;
import com.tangnurse.ai.qa.persistence.ConsultMessage;
import com.tangnurse.ai.qa.persistence.ConsultSession;
import com.tangnurse.ai.qa.persistence.HitRepository;
import com.tangnurse.ai.qa.persistence.MessageRepository;
import com.tangnurse.ai.qa.persistence.QaHit;
import com.tangnurse.ai.qa.persistence.SessionRepository;
import com.tangnurse.ai.qa.util.Hashes;
import com.tangnurse.ai.qa.util.SnowflakeIdGenerator;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * AI 慢病智能问答主流程（对应《表述文档》4.3）：
 * 会话定位 → 高频缓存 → 闸门（改写/召回/置信度）→ 回答生成 → 引用强校验 → 落库与上下文。
 */
@Service
public class QaService {

    private final QaGuardService guard;
    private final AnswerGenerator answerGenerator;
    private final ExtractiveAnswerGenerator extractiveAnswerGenerator;
    private final SessionContextStore contextStore;
    private final HotAnswerCache hotCache;
    private final FeedbackPublisher feedbackPublisher;
    private final SessionRepository sessionRepository;
    private final MessageRepository messageRepository;
    private final HitRepository hitRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final QaRuntimeProperties runtime;

    public QaService(QaGuardService guard,
                     AnswerGenerator answerGenerator,
                     ExtractiveAnswerGenerator extractiveAnswerGenerator,
                     SessionContextStore contextStore,
                     HotAnswerCache hotCache,
                     FeedbackPublisher feedbackPublisher,
                     SessionRepository sessionRepository,
                     MessageRepository messageRepository,
                     HitRepository hitRepository,
                     SnowflakeIdGenerator idGenerator,
                     QaRuntimeProperties runtime) {
        this.guard = guard;
        this.answerGenerator = answerGenerator;
        this.extractiveAnswerGenerator = extractiveAnswerGenerator;
        this.contextStore = contextStore;
        this.hotCache = hotCache;
        this.feedbackPublisher = feedbackPublisher;
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.hitRepository = hitRepository;
        this.idGenerator = idGenerator;
        this.runtime = runtime;
    }

    public AskResponse ask(long userId, AskRequest request) {
        String question = normalizeQuestion(request.question());
        if (question.isEmpty()) {
            throw ApiException.badRequest("question 不能为空");
        }
        long sessionId = resolveSession(userId, request.sessionId(), question);

        String cacheKey = Hashes.sha256Hex(question);
        String answer;
        List<CiteItem> cites;
        boolean degraded;
        String answerMode;
        double score;

        Optional<CachedAnswer> cached = hotCache.get(cacheKey);
        if (cached.isPresent()) {
            CachedAnswer c = cached.get();
            answer = c.answer();
            cites = c.cites();
            degraded = c.degraded();
            answerMode = "cache";
            score = c.confidenceScore();
        } else {
            QaDecision decision = guard.decide(question);
            score = decision.confidence().score();
            if (!decision.answerAllowed()) {
                answer = decision.fallbackAnswer();
                cites = List.of();
                degraded = true;
                answerMode = "fallback";
            } else {
                List<Turn> history = contextStore.load(sessionId, runtime.getContext().getMaxTurns());
                AnswerRequest answerRequest = new AnswerRequest(
                        question, decision.rewrite(), decision.chunks(), history, decision.highRisk());
                GeneratedAnswer generated = answerGenerator.generate(answerRequest);
                List<RetrievedChunk> valid = CitationChecker.restrict(generated.citedChunkIds(), decision.chunks());
                if (valid.isEmpty() && !"extractive".equals(generated.mode())) {
                    generated = extractiveAnswerGenerator.generate(answerRequest);
                    valid = CitationChecker.restrict(generated.citedChunkIds(), decision.chunks());
                }
                answer = generated.content();
                cites = valid.stream().map(CiteItem::from).toList();
                degraded = generated.degraded();
                answerMode = generated.mode();
                if (!cites.isEmpty()) {
                    hotCache.record(cacheKey, new CachedAnswer(answer, cites, degraded, score));
                }
            }
        }

        LocalDateTime now = LocalDateTime.now();
        messageRepository.insert(new ConsultMessage(
                idGenerator.nextId(), sessionId, ConsultMessage.ROLE_USER, question, "", now));
        long assistantMessageId = idGenerator.nextId();
        String citeDocs = cites.stream()
                .map(CiteItem::docId)
                .distinct()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        messageRepository.insert(new ConsultMessage(
                assistantMessageId, sessionId, ConsultMessage.ROLE_ASSISTANT, answer, citeDocs, LocalDateTime.now()));
        for (CiteItem cite : cites) {
            hitRepository.insert(new QaHit(
                    idGenerator.nextId(),
                    assistantMessageId,
                    cite.docId(),
                    cite.chunkId(),
                    cite.chunkNo(),
                    cite.chapter(),
                    cite.contentType(),
                    BigDecimal.valueOf(cite.score())));
        }
        sessionRepository.updateLastQuestion(sessionId, question);
        contextStore.append(sessionId, question, answer);

        return new AskResponse(sessionId, assistantMessageId, answer, cites,
                FallbackAnswerFactory.RISK_TIP, degraded, answerMode, score);
    }

    public HistoryResponse history(long userId, long sessionId, int page, int size) {
        ConsultSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("会话不存在: " + sessionId));
        requireOwner(session, userId);

        int currentPage = Math.max(1, page);
        int pageSize = Math.min(50, Math.max(1, size));
        long total = messageRepository.countBySession(sessionId);
        List<ConsultMessage> messages = messageRepository.page(sessionId, (currentPage - 1) * pageSize, pageSize);

        List<Long> assistantIds = messages.stream()
                .filter(m -> m.role() == ConsultMessage.ROLE_ASSISTANT)
                .map(ConsultMessage::id)
                .toList();
        Map<Long, List<CiteItem>> citesByMessage = new HashMap<>();
        for (QaHit hit : hitRepository.findByMessageIds(assistantIds)) {
            citesByMessage.computeIfAbsent(hit.messageId(), k -> new ArrayList<>())
                    .add(new CiteItem(hit.docId(),
                            hit.chunkId() == null ? 0L : hit.chunkId(),
                            hit.chunkNo(),
                            hit.chapter(),
                            hit.contentType(),
                            hit.hitScore() == null ? 0.0 : hit.hitScore().doubleValue()));
        }

        List<HistoryResponse.MessageItem> records = new ArrayList<>(messages.size());
        for (ConsultMessage message : messages) {
            records.add(new HistoryResponse.MessageItem(
                    message.id(),
                    message.role(),
                    message.content(),
                    parseDocIds(message.citeDocs()),
                    citesByMessage.getOrDefault(message.id(), List.of()),
                    message.createTime() == null ? null : DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(message.createTime())));
        }
        return new HistoryResponse(sessionId, total, currentPage, pageSize, records);
    }

    public void feedback(long userId, FeedbackRequest request) {
        ConsultMessage message = messageRepository.findById(request.messageId())
                .orElseThrow(() -> ApiException.notFound("消息不存在: " + request.messageId()));
        if (message.role() != ConsultMessage.ROLE_ASSISTANT) {
            throw ApiException.badRequest("只能对助手回答提交反馈");
        }
        ConsultSession session = sessionRepository.findById(message.sessionId())
                .orElseThrow(() -> ApiException.notFound("会话不存在: " + message.sessionId()));
        requireOwner(session, userId);
        feedbackPublisher.publish(new FeedbackEvent(
                message.id(), userId, request.score(), request.comment(), System.currentTimeMillis()));
    }

    private long resolveSession(long userId, Long sessionId, String question) {
        if (sessionId == null) {
            long id = idGenerator.nextId();
            sessionRepository.insert(ConsultSession.newSession(id, userId, question, LocalDateTime.now()));
            return id;
        }
        ConsultSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("会话不存在: " + sessionId));
        requireOwner(session, userId);
        return session.id();
    }

    private static void requireOwner(ConsultSession session, long userId) {
        if (session.userId() != userId) {
            throw ApiException.forbidden("无权访问该会话");
        }
    }

    private static String normalizeQuestion(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.strip().replaceAll("\\s+", " ");
    }

    private static List<Long> parseDocIds(String citeDocs) {
        if (citeDocs == null || citeDocs.isBlank()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : citeDocs.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.parseLong(trimmed));
            } catch (NumberFormatException ignored) {
                // 忽略历史脏数据
            }
        }
        return ids;
    }
}
