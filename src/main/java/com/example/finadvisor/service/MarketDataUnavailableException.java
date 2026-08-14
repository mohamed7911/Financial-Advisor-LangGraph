package com.example.finadvisor.service;

public class MarketDataUnavailableException extends Exception {

    public MarketDataUnavailableException(String message) {
        super(message);
    }

    public MarketDataUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
