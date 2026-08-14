package com.example.finadvisor.model;

import java.util.LinkedHashMap;
import java.util.Map;

public final class SamplePortfolio {

    private SamplePortfolio() {
    }

    public static Map<String, Object> get() {
        Map<String, Object> portfolio = new LinkedHashMap<>();
        portfolio.put("owner", "Demo User");
        portfolio.put("age", 42);
        portfolio.put("targetRetirementAge", 65);
        portfolio.put("totalValueUsd", 50_000);

        Map<String, Object> holdings = new LinkedHashMap<>();
        holdings.put("US_STOCKS_ETF", 45);   // percent allocation
        holdings.put("INTL_STOCKS_ETF", 15);
        holdings.put("BONDS_ETF", 25);
        holdings.put("CASH", 15);
        portfolio.put("holdingsPercent", holdings);

        return portfolio;
    }
}
