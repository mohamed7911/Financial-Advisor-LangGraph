package com.example.finadvisor.graph;

import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class AdvisorState extends AgentState {

    public static final String USER_QUESTION = "userQuestion";
    public static final String PORTFOLIO = "portfolio";
    public static final String DECLARED_RISK_PROFILE = "declaredRiskProfile";
    public static final String MARKET_DATA = "marketData";
    public static final String ASSESSED_RISK_LEVEL = "assessedRiskLevel";
    public static final String HIGH_RISK = "highRisk";
    public static final String MISSING_FIELDS = "missingFields";
    public static final String RECOMMENDATION = "recommendation";
    public static final String LAST_GEN_NODE = "lastGenNode";
    public static final String COMPLIANCE_PASSED = "compliancePassed";
    public static final String COMPLIANCE_FEEDBACK = "complianceFeedback";
    public static final String COMPLIANCE_RETRIES = "complianceRetries";
    public static final String FINAL_ANSWER = "finalAnswer";
    public static final String TRACE = "trace";
    public static final String INFO_LOOPS = "infoLoops";
    public static final String THREAD_ID = "threadId";

    public static final int MAX_COMPLIANCE_RETRIES = 2;
    public static final int MAX_INFO_LOOPS = 1;

    public static final Map<String, Channel<?>> SCHEMA = Map.ofEntries(
            Map.entry(USER_QUESTION, Channels.base(() -> "")),
            Map.entry(PORTFOLIO, Channels.base(() -> Map.<String, Object>of())),
            Map.entry(DECLARED_RISK_PROFILE, Channels.base(() -> "")),
            Map.entry(MARKET_DATA, Channels.base(() -> Map.<String, Object>of())),
            Map.entry(ASSESSED_RISK_LEVEL, Channels.base(() -> "")),
            Map.entry(HIGH_RISK, Channels.base(() -> Boolean.FALSE)),
            Map.entry(MISSING_FIELDS, Channels.base(() -> List.<String>of())),
            Map.entry(RECOMMENDATION, Channels.base(() -> "")),
            Map.entry(LAST_GEN_NODE, Channels.base(() -> "")),
            Map.entry(COMPLIANCE_PASSED, Channels.base(() -> Boolean.FALSE)),
            Map.entry(COMPLIANCE_FEEDBACK, Channels.base(() -> "")),
            Map.entry(COMPLIANCE_RETRIES, Channels.base(() -> 0)),
            Map.entry(FINAL_ANSWER, Channels.base(() -> "")),
            Map.entry(TRACE, Channels.appender(ArrayList::new)),
            Map.entry(INFO_LOOPS, Channels.base(() -> 0)),
            Map.entry(THREAD_ID, Channels.base(() -> ""))
    );

    public AdvisorState(Map<String, Object> initData) {
        super(initData);
    }

    public String userQuestion() {
        return this.<String>value(USER_QUESTION).orElse("");
    }

    public Map<String, Object> portfolio() {
        return this.<Map<String, Object>>value(PORTFOLIO).orElse(Map.of());
    }

    public String declaredRiskProfile() {
        return this.<String>value(DECLARED_RISK_PROFILE).orElse("");
    }

    public Map<String, Object> marketData() {
        return this.<Map<String, Object>>value(MARKET_DATA).orElse(Map.of());
    }

    public String assessedRiskLevel() {
        return this.<String>value(ASSESSED_RISK_LEVEL).orElse("");
    }

    public boolean highRisk() {
        return this.<Boolean>value(HIGH_RISK).orElse(Boolean.FALSE);
    }

    public List<String> missingFields() {
        return this.<List<String>>value(MISSING_FIELDS).orElse(List.of());
    }

    public String recommendation() {
        return this.<String>value(RECOMMENDATION).orElse("");
    }

    public String lastGenNode() {
        return this.<String>value(LAST_GEN_NODE).orElse("");
    }

    public boolean compliancePassed() {
        return this.<Boolean>value(COMPLIANCE_PASSED).orElse(Boolean.FALSE);
    }

    public String complianceFeedback() {
        return this.<String>value(COMPLIANCE_FEEDBACK).orElse("");
    }

    public int complianceRetries() {
        return this.<Integer>value(COMPLIANCE_RETRIES).orElse(0);
    }

    public String finalAnswer() {
        return this.<String>value(FINAL_ANSWER).orElse("");
    }

    public List<String> trace() {
        return this.<List<String>>value(TRACE).orElse(List.of());
    }

    public int infoLoops() {
        return this.<Integer>value(INFO_LOOPS).orElse(0);
    }

    public String threadId() {
        return this.<String>value(THREAD_ID).orElse("");
    }

    public Consumer<String> tokenSink() {
        return TokenSinks.get(threadId());
    }
}
