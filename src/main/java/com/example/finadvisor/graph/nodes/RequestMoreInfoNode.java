package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import org.bsc.langgraph4j.action.NodeAction;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class RequestMoreInfoNode implements NodeAction<AdvisorState> {

    @Override
    public Map<String, Object> apply(AdvisorState state) {
        return Map.of(
                AdvisorState.INFO_LOOPS, state.infoLoops() + 1,
                AdvisorState.TRACE, List.of("requestMoreInfo: resumed with the user's answers, handing back to analyzePortfolio to re-check")
        );
    }
}
