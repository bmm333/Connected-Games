package com.connectedgames.identity.domain.device;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class DeviceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T20:00:00Z");

    private static Device paired() {
        return Device.pair(new DeviceId(UUID.randomUUID()), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                Surface.KIOSK, NOW);
    }

    @Test
    void aDisplayIsSeenWhenItIsPaired() {
        Device device = paired();

        assertThat(device.pairedAt()).isEqualTo(NOW);
        assertThat(device.lastSeenAt()).isEqualTo(NOW);
    }

    @Test
    void beingSeenMovesOnlyTheLastSeen() {
        Device device = paired();
        Instant later = NOW.plus(Duration.ofMinutes(15));

        Device seen = device.seen(later);

        assertThat(seen.lastSeenAt()).isEqualTo(later);
        assertThat(seen.pairedAt()).isEqualTo(NOW);
        assertThat(seen.id()).isEqualTo(device.id());
        assertThat(seen.tableId()).isEqualTo(device.tableId());
    }

    @Test
    void theLastSeenNeverGoesBack() {
        Device seen = paired().seen(NOW.plus(Duration.ofMinutes(15)));

        assertThat(seen.seen(NOW.plus(Duration.ofMinutes(10)))).isEqualTo(seen);
        assertThat(seen.seen(seen.lastSeenAt())).isEqualTo(seen);
    }

    @Test
    void aDisplayCannotBeSeenBeforeItIsPaired() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Device(new DeviceId(UUID.randomUUID()),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Surface.KIOSK, NOW, NOW.minusSeconds(1)));
    }

    @Test
    void needsALastSeen() {
        assertThatNullPointerException().isThrownBy(() -> new Device(new DeviceId(UUID.randomUUID()),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Surface.KIOSK, NOW, null));
    }
}
