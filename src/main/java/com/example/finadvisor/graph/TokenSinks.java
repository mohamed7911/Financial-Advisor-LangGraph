package com.example.finadvisor.graph;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class TokenSinks {

    private static final Map<String, Consumer<String>> SINKS = new ConcurrentHashMap<>();
    private static final Consumer<String> NO_OP = token -> {
    };

    private TokenSinks() {
    }

    public static void bind(String threadId, Consumer<String> sink) {
        SINKS.put(threadId, sink);
    }

    public static void unbind(String threadId) {
        SINKS.remove(threadId);
    }

    public static Consumer<String> get(String threadId) {
        if (threadId == null) {
            return NO_OP;
        }
        return SINKS.getOrDefault(threadId, NO_OP);
    }
}
