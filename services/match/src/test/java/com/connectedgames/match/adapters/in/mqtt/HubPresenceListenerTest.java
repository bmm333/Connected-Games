package com.connectedgames.match.adapters.in.mqtt;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.application.port.in.RecordHubPresenceUseCase;
import com.connectedgames.match.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubPresenceListenerTest {

    private static final UUID VENUE = UUID.randomUUID();
    private static final String TOPIC = "venues/" + VENUE + "/hub/presence";

    private final Map<VenueId, Boolean> recorded = new LinkedHashMap<>();
    private final HubPresenceListener listener = new HubPresenceListener(recorded::put);

    @Test
    void theHubSaysItIsOnline() {
        listener.onMessage(TOPIC, "{\"online\":true}");

        assertThat(recorded).containsExactly(Map.entry(new VenueId(VENUE), true));
    }

    @Test
    void theLastWillSaysItIsOffline() {
        listener.onMessage(TOPIC, "{\"online\":false}");

        assertThat(recorded).containsExactly(Map.entry(new VenueId(VENUE), false));
    }

    @Test
    void aClearedPresenceIsOffline() {
        listener.onMessage(TOPIC, "");

        assertThat(recorded).containsExactly(Map.entry(new VenueId(VENUE), false));
    }

    @Test
    void aBrokenPresenceIsDropped() {
        listener.onMessage(TOPIC, "{\"online\":\"yes\"}");

        assertThat(recorded).isEmpty();
    }

    @Test
    void aPresenceOnAnotherTopicIsDropped() {
        listener.onMessage("venues/" + VENUE + "/tables/x/status", "{\"online\":true}");

        assertThat(recorded).isEmpty();
    }

    @Test
    void aPresenceThatCannotBeStoredGoesBackToTheClientSoItIsReadAgain() {
        IllegalStateException down = new IllegalStateException("database down");
        RecordHubPresenceUseCase failing = (venue, online) -> {
            throw down;
        };

        assertThatThrownBy(() -> new HubPresenceListener(failing).onMessage(TOPIC, "{\"online\":true}"))
                .isSameAs(down);
    }

    @Test
    void anUnreadablePresenceIsNotReadAgain() {
        RecordHubPresenceUseCase failing = (venue, online) -> {
            throw new IllegalStateException("never called");
        };

        assertThatCode(() -> new HubPresenceListener(failing).onMessage(TOPIC, "{\"online\":\"yes\"}"))
                .doesNotThrowAnyException();
    }
}
