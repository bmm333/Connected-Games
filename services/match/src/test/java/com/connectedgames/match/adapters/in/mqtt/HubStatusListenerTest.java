package com.connectedgames.match.adapters.in.mqtt;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.match.application.port.in.RecordHubStatusUseCase;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class HubStatusListenerTest {

    private static final UUID VENUE = UUID.randomUUID();
    private static final UUID TABLE = UUID.randomUUID();
    private static final String TOPIC = "venues/" + VENUE + "/hub/status";
    private static final String STATUS = """
            {"version":"1.4.0","tables":["%s"],"pendingEvents":3,"localBroker":true}""".formatted(TABLE);

    private final Map<VenueId, HubStatus> recorded = new LinkedHashMap<>();
    private final HubStatusListener listener = new HubStatusListener(recorded::put);

    @Test
    void theStatusOfTheHubIsRecordedForTheVenueOfTheTopic() {
        listener.onMessage(TOPIC, STATUS);

        assertThat(recorded).containsExactly(Map.entry(new VenueId(VENUE),
                new HubStatus("1.4.0", List.of(new TableId(TABLE)), 3, true)));
    }

    @Test
    void aBrokenStatusIsDropped() {
        listener.onMessage(TOPIC, "{\"version\":\"1.4.0\",\"tables\":[],\"pendingEvents\":-3,\"localBroker\":true}");

        assertThat(recorded).isEmpty();
    }

    @Test
    void anEmptyStatusIsDropped() {
        listener.onMessage(TOPIC, "");

        assertThat(recorded).isEmpty();
    }

    @Test
    void aStatusOnAnotherTopicIsDropped() {
        listener.onMessage("venues/" + VENUE + "/hub/presence", STATUS);
        listener.onMessage("venues/not-a-venue/hub/status", STATUS);

        assertThat(recorded).isEmpty();
    }

    @Test
    void aFailureDoesNotStopTheListener() {
        RecordHubStatusUseCase failing = (venue, status) -> {
            throw new IllegalStateException("boom");
        };

        assertThatCode(() -> new HubStatusListener(failing).onMessage(TOPIC, STATUS)).doesNotThrowAnyException();
    }
}
