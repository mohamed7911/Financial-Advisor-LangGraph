package com.example.finadvisor.graph;

import com.example.finadvisor.graph.nodes.*;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.BaseCheckpointSaver;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

@Configuration
public class GraphConfig {

    public static final String FETCH_MARKET_DATA = "fetchMarketData";
    public static final String ANALYZE_PORTFOLIO = "analyzePortfolio";
    public static final String REQUEST_MORE_INFO = "requestMoreInfo";
    public static final String ASSESS_RISK = "assessRisk";
    public static final String GENERATE_RECOMMENDATION = "generateRecommendation";
    public static final String GENERATE_CONSERVATIVE_RECOMMENDATION = "generateConservativeRecommendation";
    public static final String COMPLIANCE_CHECK = "complianceCheck";
    public static final String FINALIZE = "finalize";

    @Bean
    public BaseCheckpointSaver checkpointSaver() {
        return new MemorySaver();
    }

    @Bean
    public CompiledGraph<AdvisorState> advisorGraph(
            BaseCheckpointSaver checkpointSaver,
            FetchMarketDataNode fetchMarketData,
            AnalyzePortfolioNode analyzePortfolio,
            RequestMoreInfoNode requestMoreInfo,
            AssessRiskNode assessRisk,
            GenerateRecommendationNode generateRecommendation,
            GenerateConservativeRecommendationNode generateConservativeRecommendation,
            ComplianceCheckNode complianceCheck,
            FinalizeNode finalize) throws GraphStateException {

        StateGraph<AdvisorState> graph = new StateGraph<>(AdvisorState.SCHEMA, AdvisorState::new)
                .addNode(FETCH_MARKET_DATA, node_async(fetchMarketData))
                .addNode(ANALYZE_PORTFOLIO, node_async(analyzePortfolio))
                .addNode(REQUEST_MORE_INFO, node_async(requestMoreInfo))
                .addNode(ASSESS_RISK, node_async(assessRisk))
                .addNode(GENERATE_RECOMMENDATION, node_async(generateRecommendation))
                .addNode(GENERATE_CONSERVATIVE_RECOMMENDATION, node_async(generateConservativeRecommendation))
                .addNode(COMPLIANCE_CHECK, node_async(complianceCheck))
                .addNode(FINALIZE, node_async(finalize))

                .addEdge(START, FETCH_MARKET_DATA)
                .addEdge(FETCH_MARKET_DATA, ANALYZE_PORTFOLIO)

                // Cycle 1: incomplete data loops through requestMoreInfo and back.
                .addConditionalEdges(ANALYZE_PORTFOLIO, edge_async(this::routeAfterAnalyze),
                        Map.of("complete", ASSESS_RISK, "incomplete", REQUEST_MORE_INFO))
                .addEdge(REQUEST_MORE_INFO, ANALYZE_PORTFOLIO)

                // High risk -> more conservative generation path.
                .addConditionalEdges(ASSESS_RISK, edge_async(this::routeAfterRisk),
                        Map.of("highRisk", GENERATE_CONSERVATIVE_RECOMMENDATION, "normal", GENERATE_RECOMMENDATION))

                .addEdge(GENERATE_RECOMMENDATION, COMPLIANCE_CHECK)
                .addEdge(GENERATE_CONSERVATIVE_RECOMMENDATION, COMPLIANCE_CHECK)

                // Cycle 2: retry loop back to whichever generation node produced the draft.
                .addConditionalEdges(COMPLIANCE_CHECK, edge_async(this::routeAfterCompliance),
                        Map.of(
                                "pass", FINALIZE,
                                "giveUp", FINALIZE,
                                "retryStandard", GENERATE_RECOMMENDATION,
                                "retryConservative", GENERATE_CONSERVATIVE_RECOMMENDATION))

                .addEdge(FINALIZE, END);

        CompileConfig compileConfig = CompileConfig.builder()
                .checkpointSaver(checkpointSaver)
                .interruptBefore(REQUEST_MORE_INFO)
                .build();

        return graph.compile(compileConfig);
    }

    private String routeAfterAnalyze(AdvisorState state) {
        boolean complete = state.missingFields().isEmpty();
        if (complete) {
            return "complete";
        }
        if (state.infoLoops() >= AdvisorState.MAX_INFO_LOOPS) {
            return "complete";
        }
        return "incomplete";
    }

    private String routeAfterRisk(AdvisorState state) {
        return state.highRisk() ? "highRisk" : "normal";
    }

    private String routeAfterCompliance(AdvisorState state) {
        if (state.compliancePassed()) {
            return "pass";
        }
        if (state.complianceRetries() >= AdvisorState.MAX_COMPLIANCE_RETRIES) {
            return "giveUp";
        }
        return GENERATE_CONSERVATIVE_RECOMMENDATION.equals(state.lastGenNode()) ? "retryConservative" : "retryStandard";
    }
}
