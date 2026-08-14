package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.StreamingResponseHandler;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

abstract class AbstractGenerateRecommendationNode implements NodeAction<AdvisorState> {

    private static final long HANG_BACKSTOP_SECONDS = 180;

    private final StreamingChatLanguageModel chatModel;
    private final boolean conservative;
    private final String nodeName;
    private final String draftDescription;

    protected AbstractGenerateRecommendationNode(StreamingChatLanguageModel chatModel,
                                                 boolean conservative,
                                                 String nodeName,
                                                 String draftDescription) {
        this.chatModel = chatModel;
        this.conservative = conservative;
        this.nodeName = nodeName;
        this.draftDescription = draftDescription;
    }

    @Override
    public Map<String, Object> apply(AdvisorState state) {
        String system = RecommendationPrompts.systemPrompt(conservative);
        String user = RecommendationPrompts.userPrompt(state);
        Consumer<String> tokenSink = state.tokenSink();

        Response<AiMessage> response = generateBlocking(system, user, tokenSink);
        String draft = response.content().text();

        return Map.of(
                AdvisorState.RECOMMENDATION, draft,
                AdvisorState.LAST_GEN_NODE, nodeName,
                AdvisorState.TRACE, List.of(nodeName + ": " + draftDescription + " (" + draft.length() + " chars)")
        );
    }

    private Response<AiMessage> generateBlocking(String system, String user, Consumer<String> tokenSink) {
        CompletableFuture<Response<AiMessage>> future = new CompletableFuture<>();

        chatModel.generate(
                List.of(SystemMessage.from(system), UserMessage.from(user)),
                new StreamingResponseHandler<AiMessage>() {
                    @Override
                    public void onNext(String token) {
                        tokenSink.accept(token);
                    }

                    @Override
                    public void onComplete(Response<AiMessage> response) {
                        future.complete(response);
                    }

                    @Override
                    public void onError(Throwable error) {
                        future.completeExceptionally(error);
                    }
                });

        try {
            return future.get(HANG_BACKSTOP_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new RuntimeException("LLM streaming call failed", cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("LLM streaming call interrupted", e);
        } catch (TimeoutException e) {
            throw new RuntimeException(
                    "LLM streaming call did not complete within " + HANG_BACKSTOP_SECONDS + "s", e);
        }
    }
}
