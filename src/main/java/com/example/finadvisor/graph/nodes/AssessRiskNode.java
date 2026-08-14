package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import org.bsc.langgraph4j.action.NodeAction;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class AssessRiskNode implements NodeAction<AdvisorState> {

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> apply(AdvisorState state) {
        Map<String, Object> portfolio = state.portfolio();
        Map<String, Object> holdings = (Map<String, Object>) portfolio.getOrDefault("holdingsPercent", Map.of());

        int equityPercent = numeric(holdings.get("US_STOCKS_ETF")) + numeric(holdings.get("INTL_STOCKS_ETF"));
        int age = numeric(portfolio.get("age"));
        int targetRetirementAge = numeric(portfolio.get("targetRetirementAge"));
        int yearsToRetirement = Math.max(targetRetirementAge - age, 0);

        String declared = state.declaredRiskProfile().toLowerCase();
        boolean declaredAggressive = declared.contains("aggressive") || declared.contains("high");

        boolean structurallyRisky = equityPercent >= 80 && yearsToRetirement > 0 && yearsToRetirement <= 10;
        boolean highRisk = declaredAggressive || structurallyRisky;

        String level;
        if (highRisk) {
            level = "aggressive";
        } else if (declared.contains("conservative") || declared.contains("low")) {
            level = "conservative";
        } else {
            level = "moderate";
        }

        String reason = structurallyRisky
                ? String.format("equity concentration is %d%% with only %d years to target retirement", equityPercent, yearsToRetirement)
                : "based on declared profile '" + (declared.isBlank() ? "moderate (default)" : declared) + "'";

        return Map.of(
                AdvisorState.ASSESSED_RISK_LEVEL, level,
                AdvisorState.HIGH_RISK, highRisk,
                AdvisorState.TRACE, List.of("assessRisk: level=" + level + " (" + reason + ")")
        );
    }

    private int numeric(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        return 0;
    }
}
