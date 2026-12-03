package com.connectedgames.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private final MutableClock clock = new MutableClock();
    private final RateLimiter limiter = new RateLimiter(3, Duration.ofMinutes(1), clock);

    private void use(String client, int times) {
        for (int index = 0; index < times; index++) {
            assertThat(limiter.waitFor(client)).isEmpty();
        }
    }

    @Test
    void theFirstCallsOfAWindowPass() {
        use("a", 3);
    }

    @Test
    void theNextOneWaitsForTheEndOfTheWindow() {
        use("a", 3);

        assertThat(limiter.waitFor("a")).contains(Duration.ofMinutes(1));
    }

    @Test
    void theWaitShrinksAsTimePasses() {
        use("a", 3);
        clock.advance(Duration.ofSeconds(45));

        assertThat(limiter.waitFor("a")).contains(Duration.ofSeconds(15));
    }

    @Test
    void refusedCallsDoNotMoveTheEndOfTheWindow() {
        use("a", 3);
        limiter.waitFor("a");
        clock.advance(Duration.ofSeconds(30));
        limiter.waitFor("a");

        assertThat(limiter.waitFor("a")).contains(Duration.ofSeconds(30));
    }

    @Test
    void justBeforeTheEndTheClientStillWaits() {
        use("a", 3);
        clock.advance(Duration.ofMinutes(1).minusMillis(1));

        assertThat(limiter.waitFor("a")).contains(Duration.ofMillis(1));
    }

    @Test
    void atTheEndOfTheWindowTheCountStartsAgain() {
        use("a", 3);
        clock.advance(Duration.ofMinutes(1));

        use("a", 3);
        assertThat(limiter.waitFor("a")).isPresent();
    }

    @Test
    void eachClientHasItsOwnCount() {
        use("a", 3);

        use("b", 3);
        assertThat(limiter.waitFor("a")).isPresent();
        assertThat(limiter.waitFor("b")).isPresent();
    }

    @Test
    void theOldWindowsAreForgottenWhenThereAreTooMany() {
        for (int index = 0; index < RateLimiter.SWEEP_ABOVE; index++) {
            limiter.waitFor("old-" + index);
        }
        clock.advance(Duration.ofMinutes(2));

        limiter.waitFor("new");

        assertThat(limiter.tracked()).isEqualTo(1);
    }

    @Test
    void theLiveWindowsSurviveTheSweep() {
        use("busy", 3);
        for (int index = 0; index < RateLimiter.SWEEP_ABOVE; index++) {
            limiter.waitFor("other-" + index);
        }

        assertThat(limiter.waitFor("busy")).isPresent();
        assertThat(limiter.tracked()).isGreaterThan(RateLimiter.SWEEP_ABOVE);
    }

    @Test
    void manyCallsAtTheSameTimeAreCountedOneByOne() throws Exception {
        RateLimiter shared = new RateLimiter(50, Duration.ofMinutes(1), clock);
        List<Future<Boolean>> calls = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(16)) {
            for (int index = 0; index < 400; index++) {
                calls.add(pool.submit(() -> shared.waitFor("a").isEmpty()));
            }
        }

        int passed = 0;
        for (Future<Boolean> call : calls) {
            if (call.get()) {
                passed++;
            }
        }
        assertThat(passed).isEqualTo(50);
    }
}
