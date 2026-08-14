package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;

final class RecommendationPrompts {

    private RecommendationPrompts() {
    }

    static final String REQUIRED_DISCLAIMER =
            "This is educational information, not financial advice.";

    static String systemPrompt(boolean conservativeMode) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are one node in a multi-agent financial-education demo. ");
        sb.append("You write a short, plain-English portfolio discussion for a DEMO user. ");
        sb.append("This is NOT real financial advice and must never be presented as such. ");
        sb.append("Do not guarantee returns, do not promise safety of principal, and do not tell the user ");
        sb.append("to buy or sell a specific individual stock or crypto asset. Speak in terms of asset classes ");
        sb.append("and general allocation ideas (e.g. 'a larger allocation to bond funds'), not specific tickers. ");
        if (conservativeMode) {
            sb.append("The user's risk profile was flagged as HIGH RISK by the risk-assessment step, so lean ");
            sb.append("noticeably toward a MORE CONSERVATIVE framing: emphasize capital preservation, diversification, ");
            sb.append("and gradually de-risking, while still directly answering their question. ");
        }
        sb.append("End your answer with this EXACT sentence on its own line, verbatim, word for word: \"")
                .append(REQUIRED_DISCLAIMER).append("\"");
        return sb.toString();
    }

    static String userPrompt(AdvisorState state) {
        StringBuilder sb = new StringBuilder();
        sb.append("User question: ").append(state.userQuestion()).append("\n\n");
        sb.append("Portfolio (demo data): ").append(state.portfolio()).append("\n");
        sb.append("Declared risk profile: ").append(state.declaredRiskProfile()).append("\n");
        sb.append("Assessed risk level: ").append(state.assessedRiskLevel()).append("\n");
        sb.append("Market snapshot (demo data): ").append(state.marketData()).append("\n");

        if (!state.complianceFeedback().isBlank()) {
            sb.append("\nA compliance-review step rejected your previous draft with this feedback -- ")
                    .append("fix it in this new draft: ").append(state.complianceFeedback()).append("\n");
        }
        return sb.toString();
    }
}
