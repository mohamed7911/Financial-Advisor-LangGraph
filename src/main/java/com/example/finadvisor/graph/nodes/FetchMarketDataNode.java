package com.example.finadvisor.graph.nodes;

import com.example.finadvisor.graph.AdvisorState;
import com.example.finadvisor.service.MarketDataService;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FetchMarketDataNode implements NodeAction<AdvisorState> {

    private static final Logger log = LoggerFactory.getLogger(FetchMarketDataNode.class);

    private final MarketDataService marketDataService;

    public FetchMarketDataNode(MarketDataService marketDataService) {
        this.marketDataService = marketDataService;
    }

    @Override
    public Map<String, Object> apply(AdvisorState state) {
        if (marketDataService.isConfigured()) {
            try {
                Map<String, Object> live = marketDataService.fetchSnapshot();
                return Map.of(
                        AdvisorState.MARKET_DATA, live,
                        AdvisorState.TRACE, List.of("fetchMarketData: pulled live snapshot (" + summarize(live) + ")")
                );
            } catch (Exception ex) {
                log.warn("Live market data fetch failed, falling back to demo snapshot: {}", ex.getMessage());
            }
        }

        Map<String, Object> demo = demoSnapshot();
        String reason = marketDataService.isConfigured()
                ? "live fetch unavailable right now, using demo snapshot"
                : "no market-data API key configured, using demo snapshot";
        return Map.of(
                AdvisorState.MARKET_DATA, demo,
                AdvisorState.TRACE, List.of("fetchMarketData: " + reason + " (" + summarize(demo) + ")")
        );
    }

    private Map<String, Object> demoSnapshot() {
        Map<String, Object> marketData = new LinkedHashMap<>();
        marketData.put("sp500YtdReturnPercent", 9.4);
        marketData.put("bondIndexYtdReturnPercent", 2.1);
        marketData.put("tenYearTreasuryYieldPercent", 4.3);
        marketData.put("inflationRatePercent", 2.9);
        marketData.put("marketVolatilityIndex", "moderate");
        marketData.put("asOf", "demo-data, not live");
        return marketData;
    }

    private String summarize(Map<String, Object> marketData) {
        return "S&P500 YTD " + marketData.get("sp500YtdReturnPercent")
                + "%, 10Y yield " + marketData.get("tenYearTreasuryYieldPercent") + "%";
    }
}
