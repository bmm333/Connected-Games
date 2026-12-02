package com.connectedgames.tournament.infrastructure;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.TournamentMatch;

@SpringBootTest
@Import({TestcontainersConfiguration.class, MqttScenario.Doubles.class})
class TournamentMqttStartupTest extends MqttScenario {

    private static final Broker BROKER = Broker.start();

    @DynamicPropertySource
    static void mqtt(DynamicPropertyRegistry registry) {
        registry.add("tournament.mqtt.url", BROKER::serviceUrl);
    }

    @Test
    void aServiceStartedBeforeTheBrokerSubscribesWhenTheBrokerComesUp() {
        TournamentId id = startedTournament(2);
        TournamentMatch last = firstRound(id).getFirst();

        BROKER.connect();
        awaitSubscription(1);
        BROKER.publish(played(last, Side.RED, UUID.randomUUID()));

        awaitRecorded(id, last, Side.RED);
    }
}
