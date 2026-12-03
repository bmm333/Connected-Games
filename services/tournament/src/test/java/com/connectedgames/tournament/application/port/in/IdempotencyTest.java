package com.connectedgames.tournament.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class IdempotencyTest {

    private static final UUID KEY = new UUID(5, 1);

    @Test
    void keepsWhatItIsGiven() {
        Idempotency idempotency = new Idempotency("user-1", KEY, "abc");

        assertThat(idempotency.subject()).isEqualTo("user-1");
        assertThat(idempotency.key()).isEqualTo(KEY);
        assertThat(idempotency.fingerprint()).isEqualTo("abc");
    }

    @Test
    void theWindowIsTwentyFourHours() {
        assertThat(Idempotency.WINDOW).isEqualTo(Duration.ofHours(24));
    }

    @Test
    void everythingIsRequired() {
        assertThatNullPointerException().isThrownBy(() -> new Idempotency(null, KEY, "abc"));
        assertThatNullPointerException().isThrownBy(() -> new Idempotency("user-1", null, "abc"));
        assertThatNullPointerException().isThrownBy(() -> new Idempotency("user-1", KEY, null));
    }

    @Test
    void theSubjectCannotBeBlank() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Idempotency("", KEY, "abc"));
        assertThatIllegalArgumentException().isThrownBy(() -> new Idempotency("  ", KEY, "abc"));
    }

    @Test
    void aFreshCreationIsNotAReplay() {
        Created<String> created = Created.fresh("value");

        assertThat(created.value()).isEqualTo("value");
        assertThat(created.replayed()).isFalse();
    }

    @Test
    void aReplayIsMarked() {
        Created<String> created = Created.replay("value");

        assertThat(created.value()).isEqualTo("value");
        assertThat(created.replayed()).isTrue();
    }

    @Test
    void theValueIsRequired() {
        assertThatNullPointerException().isThrownBy(() -> Created.fresh(null));
        assertThatNullPointerException().isThrownBy(() -> Created.replay(null));
    }
}
