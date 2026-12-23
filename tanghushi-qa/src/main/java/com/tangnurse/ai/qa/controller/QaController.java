package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.dto.AskRequest;
import com.tangnurse.ai.qa.dto.AskResponse;
import com.tangnurse.ai.qa.dto.FeedbackRequest;
import com.tangnurse.ai.qa.dto.HistoryResponse;
import com.tangnurse.ai.qa.observability.TraceContext;
import com.tangnurse.ai.qa.security.CurrentUser;
import com.tangnurse.ai.qa.service.QaService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ai/qa")
public class QaController {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger LOG = LoggerFactory.getLogger(QaController.class);

    private final QaService qaService;
    private final CurrentUser currentUser;

    public QaController(QaService qaService, CurrentUser currentUser) {
        this.qaService = qaService;
        this.currentUser = currentUser;
    }

    /**
     * stream=false 返回 JSON；stream=true 返回 SSE（delta 分片 + done 完整对象）。
     * 直接写 response 输出流，避免 StreamingResponseBody 与 ResponseEntity<?> 声明类型的处理器不匹配问题。
     */
    @PostMapping("/ask")
    public void ask(@Valid @RequestBody AskRequest request,
                    HttpServletResponse response) throws IOException {
        AskResponse askResponse = qaService.ask(currentUser.userId(), request);
        // C-5：把 traceId 与回答模式落到业务日志，便于用响应头的 X-Trace-Id 检索全链路
        LOG.info("问答完成 traceId={} answerMode={} stream={}",
                TraceContext.current(), askResponse.answerMode(), request.streamEnabled());
        if (request.streamEnabled()) {
            writeSse(askResponse, response);
        } else {
            writeJson(askResponse, response);
        }
    }

    @GetMapping("/message/{sessionId}")
    public HistoryResponse history(@PathVariable("sessionId") long sessionId,
                                   @RequestParam(name = "page", defaultValue = "1") int page,
                                   @RequestParam(name = "size", defaultValue = "20") int size) {
        return qaService.history(currentUser.userId(), sessionId, page, size);
    }

    @PostMapping("/feedback")
    public Map<String, Object> feedback(@Valid @RequestBody FeedbackRequest request) {
        qaService.feedback(currentUser.userId(), request);
        return Map.of("ok", true);
    }

    private static void writeJson(AskResponse body, HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getOutputStream().write(MAPPER.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void writeSse(AskResponse body, HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        OutputStream out = response.getOutputStream();
        String text = body.answer() == null ? "" : body.answer();
        try {
            for (int i = 0; i < text.length(); i += 8) {
                String piece = text.substring(i, Math.min(text.length(), i + 8));
                writeEvent(out, Map.of("type", "delta", "text", piece));
                Thread.sleep(25L);
            }
            writeEvent(out, Map.of("type", "done", "payload", body));
            out.flush();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void writeEvent(OutputStream out, Object payload) throws IOException {
        out.write("data: ".getBytes(StandardCharsets.UTF_8));
        out.write(MAPPER.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8));
        out.write("\n\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
