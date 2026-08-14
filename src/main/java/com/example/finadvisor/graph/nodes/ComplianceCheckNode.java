package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import org.bsc.langgraph4j.action.NodeAction;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Component
public class ComplianceCheckNode implements NodeAction<AdvisorState> {

    private static final Pattern GUARANTEE_LANGUAGE = Pattern.compile(
            "(?i)(" +
                    // "guarantee(d/s) [the/your/a] ... (return|profit|gain|principal|money)"
                    "\\bguarantee(d|s)?\\b(?:\\W+\\w+){0,3}?\\W+(returns?|profits?|gains?|principal|money|income)\\b" +
                    "|\\brisk[- ]free\\b" +
                    "|\\bcan'?t lose\\b" +
                    "|\\bzero risk\\b" +
                    "|\\bno risk of loss\\b" +
                    ")");

    private static final Pattern TICKER_PICK_LANGUAGE = Pattern.compile(
            "(?i)\\bbuy (shares of|stock in)\\b");

    @Override
    public Map<String, Object> apply(AdvisorState state) {
        String draft = state.recommendation();
        List<String> problems = new ArrayList<>();

        if (!draft.contains(RecommendationPrompts.REQUIRED_DISCLAIMER)) {
            problems.add("missing the required exact disclaimer sentence: \""
                    + RecommendationPrompts.REQUIRED_DISCLAIMER + "\"");
        }
        if (GUARANTEE_LANGUAGE.matcher(draft).find()) {
            problems.add("contains return-guarantee language, which is not allowed");
        }
        if (TICKER_PICK_LANGUAGE.matcher(draft).find()) {
            problems.add("recommends buying a specific individual stock instead of speaking in asset classes");
        }

        boolean passed = problems.isEmpty();
        int retries = state.complianceRetries();

        Map<String, Object> updates = new java.util.HashMap<>();
        updates.put(AdvisorState.COMPLIANCE_PASSED, passed);

        if (passed) {
            updates.put(AdvisorState.COMPLIANCE_FEEDBACK, "");
            updates.put(AdvisorState.TRACE, List.of("complianceCheck: PASSED"));
        } else {
            String feedback = String.join("; ", problems);
            updates.put(AdvisorState.COMPLIANCE_FEEDBACK, feedback);
            updates.put(AdvisorState.COMPLIANCE_RETRIES, retries + 1);
            updates.put(AdvisorState.TRACE, List.of(
                    "complianceCheck: FAILED (attempt " + (retries + 1) + "/" + AdvisorState.MAX_COMPLIANCE_RETRIES
                            + ") -- " + feedback));
        }

        return updates;
    }
}
