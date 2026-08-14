package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import org.bsc.langgraph4j.action.NodeAction;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class FinalizeNode implements NodeAction<AdvisorState> {

    @Override
    public Map<String, Object> apply(AdvisorState state) {
        String answer;
        String traceMsg;

        if (state.compliancePassed()) {
            answer = state.recommendation();
            traceMsg = "finalize: compliance passed, returning recommendation";
        } else {
            answer = state.recommendation()
                    + "\n\n⚠️ Note: our automated compliance check could not fully validate this draft after "
                    + AdvisorState.MAX_COMPLIANCE_RETRIES
                    + " attempts (" + state.complianceFeedback() + "). Treat this draft with extra skepticism, "
                    + "and remember: " + RecommendationPrompts.REQUIRED_DISCLAIMER;
            traceMsg = "finalize: compliance retries exhausted, returning last draft with an explicit caveat";
        }

        return Map.of(
                AdvisorState.FINAL_ANSWER, answer,
                AdvisorState.TRACE, List.of(traceMsg)
        );
    }
}
