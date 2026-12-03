package com.connectedgames.gateway;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

final class RateLimiter {

    static final int SWEEP_ABOVE = 10_000;

    private record Window(Instant end, int used) {
    }

    private final int limit;
    private final Duration length;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    RateLimiter(int limit, Duration length, Clock clock) {
        this.limit = limit;
        this.length = length;
        this.clock = clock;
    }

    Optional<Duration> waitFor(String client) {
        Instant now = clock.instant();
        Window window = windows.compute(client, (key, current) -> current == null || !now.isBefore(current.end())
                ? new Window(now.plus(length), 1)
                : new Window(current.end(), current.used() + 1));
        if (windows.size() > SWEEP_ABOVE) {
            windows.values().removeIf(each -> !now.isBefore(each.end()));
        }
        return window.used() <= limit ? Optional.empty() : Optional.of(Duration.between(now, window.end()));
    }

    int tracked() {
        return windows.size();
    }
}
