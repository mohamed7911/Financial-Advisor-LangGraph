package com.example.finadvisor.graph.nodes;

import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import org.springframework.stereotype.Component;

@Component
public class GenerateConservativeRecommendationNode extends AbstractGenerateRecommendationNode {

    public GenerateConservativeRecommendationNode(StreamingChatLanguageModel chatModel) {
        super(chatModel, true, "generateConservativeRecommendation",
                "drafted a capital-preservation-leaning recommendation");
    }
}
