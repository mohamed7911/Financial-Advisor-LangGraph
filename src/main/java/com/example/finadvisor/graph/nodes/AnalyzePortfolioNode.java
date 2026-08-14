package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import org.bsc.langgraph4j.action.NodeAction;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class AnalyzePortfolioNode implements NodeAction<AdvisorState> {

    @Override
    public Map<String, Object> apply(AdvisorState state) {
        List<String> missing = PortfolioValidation.missingFields(state.portfolio(), state.declaredRiskProfile());

        String traceMsg = missing.isEmpty()
                ? "analyzePortfolio: portfolio data is complete, proceeding"
                : "analyzePortfolio: missing " + missing + ", routing to requestMoreInfo";

        return Map.of(
                AdvisorState.MISSING_FIELDS, missing,
                AdvisorState.TRACE, List.of(traceMsg)
        );
    }
}
