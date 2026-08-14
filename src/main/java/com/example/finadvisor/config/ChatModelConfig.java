package com.example.finadvisor.config;

import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

// Ollama Cloud exposes the same /v1/chat/completions API as OpenAI, so we just point
// LangChain4j's OpenAiStreamingChatModel at it with a different base URL + key.
@Configuration
public class ChatModelConfig {

    @Bean
    public StreamingChatLanguageModel chatLanguageModel(
            @Value("${ollama.cloud.base-url:https://ollama.com/v1}") String baseUrl,
            @Value("${ollama.cloud.api-key:}") String apiKey,
            @Value("${ollama.cloud.model:gpt-oss:20b-cloud}") String modelName,
            @Value("${ollama.cloud.timeout-seconds:60}") long timeoutSeconds) {

        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "OLLAMA_API_KEY is not set. Create an API key at https://ollama.com/settings/keys " +
                    "and set it as the OLLAMA_API_KEY environment variable (or ollama.cloud.api-key property).");
        }

        return OpenAiStreamingChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.4)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .logRequests(false)
                .logResponses(false)
                .build();
    }
}
