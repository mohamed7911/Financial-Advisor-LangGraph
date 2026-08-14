package com.example.finadvisor.graph.nodes;

import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import org.springframework.stereotype.Component;

@Component
public class GenerateRecommendationNode extends AbstractGenerateRecommendationNode {

    public GenerateRecommendationNode(StreamingChatLanguageModel chatModel) {
        super(chatModel, false, "generateRecommendation", "drafted recommendation");
    }
}
