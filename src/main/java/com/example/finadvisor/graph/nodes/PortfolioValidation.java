package com.example.finadvisor.graph.nodes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class PortfolioValidation {

    private PortfolioValidation() {
    }

    static List<String> missingFields(Map<String, Object> portfolio, String declaredRiskProfile) {
        List<String> missing = new ArrayList<>();
        if (!(portfolio.get("holdingsPercent") instanceof Map)) {
            missing.add("holdingsPercent");
        }
        if (portfolio.get("totalValueUsd") == null) {
            missing.add("totalValueUsd");
        }
        if (portfolio.get("age") == null) {
            missing.add("age");
        }
        if (portfolio.get("targetRetirementAge") == null) {
            missing.add("targetRetirementAge");
        }
        if (declaredRiskProfile == null || declaredRiskProfile.isBlank()) {
            missing.add("declaredRiskProfile");
        }
        return missing;
    }
}
