package com.example.finadvisor.web.dto;

import java.util.Map;

public record PortfolioResponse(Map<String, Object> portfolio, String suggestedQuestion) {
}
