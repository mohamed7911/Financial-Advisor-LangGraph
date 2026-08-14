package com.example.finadvisor.service;

import com.example.finadvisor.graph.AdvisorState;
import com.example.finadvisor.graph.GraphConfig;
import com.example.finadvisor.graph.TokenSinks;
import jakarta.annotation.PreDestroy;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.state.StateSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

@Service
public class AdvisorService {

    private static final Logger log = LoggerFactory.getLogger(AdvisorService.class);

    // portfolio-nested fields that a resume's answers may fill in
    private static final List<String> PORTFOLIO_ANSWER_FIELDS =
            List.of("holdingsPercent", "totalValueUsd", "age", "targetRetirementAge");

    // each run blocks a thread on the LLM call, so cap it instead of letting a cached
    // pool grow unbounded - past this many in flight, new requests get a "busy" message
    private static final int MAX_CONCURRENT_RUNS = 8;

    private final CompiledGraph<AdvisorState> advisorGraph;
    private final ExecutorService executor;

    public AdvisorService(CompiledGraph<AdvisorState> advisorGraph) {
        this.advisorGraph = advisorGraph;
        this.executor = new ThreadPoolExecutor(
                2, MAX_CONCURRENT_RUNS,
                60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                namedThreadFactory("advisor-graph-"));
    }

    private static ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread t = new Thread(runnable, prefix + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void streamAdvice(String threadId, String question, Map<String, Object> portfolio,
                              String riskProfile, SseEmitter emitter) {
        Map<String, Object> inputs = new HashMap<>();
        inputs.put(AdvisorState.USER_QUESTION, question);
        if (portfolio != null && !portfolio.isEmpty()) {
            inputs.put(AdvisorState.PORTFOLIO, portfolio);
        }
        if (riskProfile != null && !riskProfile.isBlank()) {
            inputs.put(AdvisorState.DECLARED_RISK_PROFILE, riskProfile);
        }
        inputs.put(AdvisorState.THREAD_ID, threadId);

        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
        TokenSinks.bind(threadId, tokenSink(emitter, threadId));
        submit(emitter, () -> runGraph(GraphInput.args(inputs), config, emitter, threadId));
    }

    // answers can contain "declaredRiskProfile" and/or any PORTFOLIO_ANSWER_FIELDS -
    // the portfolio ones get merged into the existing portfolio map
    public void resumeAdvice(String threadId, Map<String, Object> answers, SseEmitter emitter) {
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();

        submit(emitter, () -> {
            Optional<StateSnapshot<AdvisorState>> snapshot;
            try {
                snapshot = advisorGraph.stateOf(config);
            } catch (Exception ex) {
                sendErrorAndComplete(emitter, "Could not look up that conversation: " + ex.getMessage());
                return;
            }
            if (snapshot.isEmpty()) {
                sendErrorAndComplete(emitter,
                        "This conversation has expired or was never started. Please ask your question again.");
                return;
            }

            Map<String, Object> portfolio = new LinkedHashMap<>(snapshot.get().state().portfolio());
            Map<String, Object> resumeValues = new HashMap<>();

            if (answers.containsKey(AdvisorState.DECLARED_RISK_PROFILE)) {
                resumeValues.put(AdvisorState.DECLARED_RISK_PROFILE, answers.get(AdvisorState.DECLARED_RISK_PROFILE));
            }
            for (String field : PORTFOLIO_ANSWER_FIELDS) {
                if (answers.containsKey(field)) {
                    portfolio.put(field, answers.get(field));
                }
            }
            resumeValues.put(AdvisorState.PORTFOLIO, portfolio);

            // the old emitter is closed by now - re-bind to this request's one
            TokenSinks.bind(threadId, tokenSink(emitter, threadId));

            runGraph(GraphInput.resume(resumeValues), config, emitter, threadId);
        });
    }

    // forwards each token as a "token" SSE event; best-effort, a dropped token isn't
    // worth failing the whole node over
    private Consumer<String> tokenSink(SseEmitter emitter, String threadId) {
        return token -> {
            try {
                emitter.send(SseEmitter.event()
                        .name("token")
                        .data(Map.of("token", token, "threadId", threadId)));
            } catch (Exception ignored) {
                // client probably disconnected, next trace/final/error send will notice
            }
        };
    }

    private void submit(SseEmitter emitter, Runnable task) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException rejected) {
            log.warn("Advisor graph run rejected: {} concurrent runs already in flight", MAX_CONCURRENT_RUNS);
            sendErrorAndComplete(emitter, "The demo is handling a few requests right now. Please try again in a moment.");
        }
    }

    private void runGraph(GraphInput input, RunnableConfig config, SseEmitter emitter, String threadId) {
        try {
            runGraphInternal(input, config, emitter, threadId);
        } finally {
            // don't leave a stale emitter registered once this call is done
            TokenSinks.unbind(threadId);
        }
    }

    private void runGraphInternal(GraphInput input, RunnableConfig config, SseEmitter emitter, String threadId) {
        try {
            AdvisorState lastState = null;

            for (NodeOutput<AdvisorState> output : advisorGraph.stream(input, config)) {
                String node = output.node();
                AdvisorState state = output.state();
                lastState = state;

                List<String> trace = state.trace();
                String latestLine = trace.isEmpty() ? node : trace.get(trace.size() - 1);

                emitter.send(SseEmitter.event()
                        .name("trace")
                        .data(Map.of("node", node, "message", latestLine, "threadId", threadId)));
            }

            boolean paused = advisorGraph.stateOf(config)
                    .map(snapshot -> GraphConfig.REQUEST_MORE_INFO.equals(snapshot.next()))
                    .orElse(false);

            if (paused) {
                List<String> missing = lastState != null ? lastState.missingFields() : List.of();
                emitter.send(SseEmitter.event()
                        .name("needInfo")
                        .data(Map.of(
                                "threadId", threadId,
                                "missingFields", missing,
                                "message", "A few details are missing before I can answer: " + missing)));
                emitter.complete();
                return;
            }

            String finalAnswer = lastState != null ? lastState.finalAnswer() : "";
            List<String> fullTrace = lastState != null ? lastState.trace() : List.of();

            emitter.send(SseEmitter.event()
                    .name("final")
                    .data(Map.of("answer", finalAnswer, "trace", fullTrace, "threadId", threadId)));
            emitter.complete();

        } catch (Exception ex) {
            log.error("Advisor graph run failed", ex);
            sendErrorAndComplete(emitter,
                    "The model provider hiccupped while generating a response. Please try again in a moment.");
        }
    }

    private void sendErrorAndComplete(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event()
                    .name("error")
                    .data(Map.of("message", message)));
            emitter.complete();
        } catch (Exception sendFailure) {
            log.warn("Could not send error event to client", sendFailure);
            emitter.completeWithError(sendFailure);
        }
    }
}
