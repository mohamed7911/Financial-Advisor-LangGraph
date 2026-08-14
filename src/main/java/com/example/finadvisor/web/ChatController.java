package com.example.finadvisor.web;

import com.example.finadvisor.model.SamplePortfolio;
import com.example.finadvisor.service.AdvisorService;
import com.example.finadvisor.web.dto.PortfolioResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private static final long SSE_TIMEOUT_MS = TimeUnit.MINUTES.toMillis(3);

    private final AdvisorService advisorService;
    private final ObjectMapper objectMapper;

    public ChatController(AdvisorService advisorService, ObjectMapper objectMapper) {
        this.advisorService = advisorService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/portfolio")
    public PortfolioResponse samplePortfolio() {
        return new PortfolioResponse(
                SamplePortfolio.get(),
                "How should I allocate a $50k portfolio for retirement in 20 years?");
    }

    // streams the graph run as SSE: a "trace" event per node, then "final", "needInfo"
    // (paused on missing portfolio fields, see /chat/resume), or "error"
    @GetMapping(path = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(
            @RequestParam String question,
            @RequestParam(required = false) String portfolioJson,
            @RequestParam(required = false) String riskProfile) {

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);

        Map<String, Object> portfolio = Map.of();
        if (portfolioJson != null && !portfolioJson.isBlank()) {
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> parsed = objectMapper.readValue(portfolioJson, Map.class);
                portfolio = parsed;
            } catch (Exception ex) {
                log.debug("Ignoring unparseable portfolioJson, treating portfolio as unsupplied", ex);
            }
        }

        String threadId = UUID.randomUUID().toString();
        advisorService.streamAdvice(threadId, question, portfolio, riskProfile, emitter);
        return emitter;
    }

    // resumes a conversation paused at requestMoreInfo with the user's answers for
    // whatever fields the "needInfo" event listed as missing
    @GetMapping(path = "/chat/resume", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter resumeChat(
            @RequestParam String threadId,
            @RequestParam String answersJson) {

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);

        Map<String, Object> answers;
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = objectMapper.readValue(answersJson, Map.class);
            answers = parsed;
        } catch (Exception ex) {
            try {
                emitter.send(SseEmitter.event().name("error").data(Map.of("message", "Could not read your answers.")));
                emitter.complete();
            } catch (Exception sendFailure) {
                emitter.completeWithError(sendFailure);
            }
            return emitter;
        }

        advisorService.resumeAdvice(threadId, answers, emitter);
        return emitter;
    }
}
