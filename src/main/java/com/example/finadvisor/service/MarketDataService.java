package com.example.finadvisor.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class MarketDataService {

    private record CacheEntry(Map<String, Object> data, Instant fetchedAt) {
    }

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    // ~1 req/sec is Alpha Vantage's free-tier burst limit
    private static final Duration MIN_CALL_SPACING = Duration.ofMillis(1100);

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final Duration cacheTtl;
    private final AtomicReference<CacheEntry> cache = new AtomicReference<>();
    private Instant lastCallAt;

    public MarketDataService(
            ObjectMapper objectMapper,
            @Value("${marketdata.alphavantage.base-url:https://www.alphavantage.co}") String baseUrl,
            @Value("${marketdata.alphavantage.api-key:}") String apiKey,
            @Value("${marketdata.alphavantage.cache-ttl-minutes:20}") long cacheTtlMinutes) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.cacheTtl = Duration.ofMinutes(cacheTtlMinutes);
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    // synchronized so two concurrent requests missing the cache don't each fire their
    // own burst of calls - one fetches, the other just waits and reads the cache
    public synchronized Map<String, Object> fetchSnapshot() throws MarketDataUnavailableException {
        CacheEntry cached = cache.get();
        if (cached != null && Duration.between(cached.fetchedAt(), Instant.now()).compareTo(cacheTtl) < 0) {
            return cached.data();
        }

        Map<String, Object> fresh = fetchLive();
        cache.set(new CacheEntry(fresh, Instant.now()));
        return fresh;
    }

    private Map<String, Object> fetchLive() throws MarketDataUnavailableException {
        NavigableMap<LocalDate, Double> sp500 = weeklyCloseSeries("SPY");
        NavigableMap<LocalDate, Double> bonds = weeklyCloseSeries("AGG");
        double treasuryYield = latestTreasuryYield();
        double inflation = latestInflation();

        LocalDate latestWeek = sp500.lastKey();
        String volatility = volatilityBucket(recentMovePercent(sp500));

        Map<String, Object> marketData = new LinkedHashMap<>();
        marketData.put("sp500YtdReturnPercent", round1(ytdReturnPercent(sp500)));
        marketData.put("bondIndexYtdReturnPercent", round1(ytdReturnPercent(bonds)));
        marketData.put("tenYearTreasuryYieldPercent", round1(treasuryYield));
        marketData.put("inflationRatePercent", round1(inflation));
        marketData.put("marketVolatilityIndex", volatility);
        marketData.put("asOf", "live via Alpha Vantage, week ending " + latestWeek);
        return marketData;
    }

    private NavigableMap<LocalDate, Double> weeklyCloseSeries(String symbol) throws MarketDataUnavailableException {
        JsonNode root = callApi("TIME_SERIES_WEEKLY", Map.of("symbol", symbol));
        JsonNode series = root.get("Weekly Time Series");
        if (series == null || !series.fields().hasNext()) {
            throw new MarketDataUnavailableException("no weekly time series returned for symbol " + symbol);
        }

        NavigableMap<LocalDate, Double> byDate = new TreeMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = series.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            JsonNode close = entry.getValue().get("4. close");
            if (close != null) {
                byDate.put(LocalDate.parse(entry.getKey()), close.asDouble());
            }
        }
        if (byDate.isEmpty()) {
            throw new MarketDataUnavailableException("weekly time series for " + symbol + " had no usable close prices");
        }
        return byDate;
    }

    private double ytdReturnPercent(NavigableMap<LocalDate, Double> series) {
        Map.Entry<LocalDate, Double> latest = series.lastEntry();
        LocalDate yearStart = LocalDate.of(latest.getKey().getYear(), 1, 1);
        Map.Entry<LocalDate, Double> baseline = series.ceilingEntry(yearStart);
        if (baseline == null) {
            baseline = series.firstEntry();
        }
        return (latest.getValue() - baseline.getValue()) / baseline.getValue() * 100.0;
    }

    private double recentMovePercent(NavigableMap<LocalDate, Double> series) {
        Iterator<Map.Entry<LocalDate, Double>> descending = series.descendingMap().entrySet().iterator();
        if (!descending.hasNext()) {
            return 0.0;
        }
        double latest = descending.next().getValue();
        if (!descending.hasNext()) {
            return 0.0;
        }
        double prior = descending.next().getValue();
        return Math.abs(latest - prior) / prior * 100.0;
    }

    // Thresholds calibrated for a WEEK-over-week move (naturally larger than a
    // day-over-day one) -- a rough demo heuristic, not a real volatility model.
    private String volatilityBucket(double weeklyMovePercent) {
        if (weeklyMovePercent >= 4.0) {
            return "high";
        }
        if (weeklyMovePercent >= 1.5) {
            return "moderate";
        }
        return "low";
    }

    private double latestTreasuryYield() throws MarketDataUnavailableException {
        JsonNode root = callApi("TREASURY_YIELD", Map.of("interval", "daily", "maturity", "10year"));
        return latestNumericValue(root, "TREASURY_YIELD");
    }

    private double latestInflation() throws MarketDataUnavailableException {
        JsonNode root = callApi("INFLATION", Map.of());
        return latestNumericValue(root, "INFLATION");
    }

    private double latestNumericValue(JsonNode root, String function) throws MarketDataUnavailableException {
        JsonNode data = root.get("data");
        if (data == null || !data.isArray()) {
            throw new MarketDataUnavailableException(function + " response had no data array");
        }
        for (JsonNode point : data) {
            JsonNode value = point.get("value");
            if (value != null && !".".equals(value.asText())) {
                return value.asDouble();
            }
        }
        throw new MarketDataUnavailableException(function + " response had no usable data points");
    }

    private JsonNode callApi(String function, Map<String, String> extraParams) throws MarketDataUnavailableException {
        waitForRateLimit();

        StringBuilder url = new StringBuilder(baseUrl)
                .append("/query?function=").append(function)
                .append("&apikey=").append(apiKey);
        extraParams.forEach((key, value) -> url.append('&').append(key).append('=').append(value));

        HttpRequest request = HttpRequest.newBuilder(URI.create(url.toString()))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception ex) {
            throw new MarketDataUnavailableException("request to Alpha Vantage (function=" + function + ") failed", ex);
        }

        if (response.statusCode() != 200) {
            throw new MarketDataUnavailableException(
                    "Alpha Vantage returned HTTP " + response.statusCode() + " for function=" + function);
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(response.body());
        } catch (Exception ex) {
            throw new MarketDataUnavailableException("could not parse Alpha Vantage response for function=" + function, ex);
        }

        for (String throttleField : new String[] {"Note", "Information", "Error Message"}) {
            if (root.has(throttleField)) {
                throw new MarketDataUnavailableException(
                        "Alpha Vantage rejected function=" + function + ": " + root.get(throttleField).asText());
            }
        }

        return root;
    }

    private void waitForRateLimit() {
        if (lastCallAt != null) {
            Duration sinceLast = Duration.between(lastCallAt, Instant.now());
            Duration remaining = MIN_CALL_SPACING.minus(sinceLast);
            if (!remaining.isNegative() && !remaining.isZero()) {
                try {
                    Thread.sleep(remaining.toMillis());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        lastCallAt = Instant.now();
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
