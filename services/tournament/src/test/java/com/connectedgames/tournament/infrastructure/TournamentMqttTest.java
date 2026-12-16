package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.TournamentMatch;

@SpringBootTest
@Import({TestcontainersConfiguration.class, MqttScenario.Doubles.class})
class TournamentMqttTest extends MqttScenario {

    private static final Broker BROKER = Broker.start();

    static {
        BROKER.connect();
    }

    @DynamicPropertySource
    static void mqtt(DynamicPropertyRegistry registry) {
        registry.add("tournament.mqtt.url", BROKER::serviceUrl);
    }

    @MockitoSpyBean
    private TournamentRepository repository;
    @Autowired
    private MqttPahoMessageDrivenChannelAdapter adapter;

    @BeforeEach
    void connected() {
        awaitSubscription(1);
    }

    @Test
    void aClosedMatchMovesTheBracketForward() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();

        BROKER.publish(played(semifinal, Side.RED, UUID.randomUUID()));

        awaitRecorded(id, semifinal, Side.RED);
    }

    @Test
    void aMessageThatCannotBeStoredIsDeliveredAgain() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();
        clearInvocations(repository);
        doThrow(new QueryTimeoutException("database is busy")).doCallRealMethod().when(repository).save(any());

        BROKER.publish(played(semifinal, Side.BLUE, UUID.randomUUID()));

        awaitRecorded(id, semifinal, Side.BLUE);
        verify(repository, times(2)).save(any());
    }

    @Test
    void aMessagePublishedWhileTheConnectionIsDownArrivesLater() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();

        BROKER.disconnect();
        BROKER.publish(played(semifinal, Side.RED, UUID.randomUUID()));
        assertThat(match(id, semifinal).outcome()).isNull();
        BROKER.connect();

        awaitRecorded(id, semifinal, Side.RED);
    }

    @Test
    void aMessagePublishedWhileTheListenerIsStoppedArrivesWhenItStarts() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();

        adapter.stop();
        BROKER.publish(played(semifinal, Side.RED, UUID.randomUUID()));
        assertThat(match(id, semifinal).outcome()).isNull();
        adapter.start();

        awaitRecorded(id, semifinal, Side.RED);
    }

    @Test
    void anUnreadableMessageDoesNotStopTheNextOne() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();

        BROKER.publish("not json");
        BROKER.publish(played(semifinal, Side.RED, UUID.randomUUID()));

        awaitRecorded(id, semifinal, Side.RED);
    }

    @Test
    void aClosedMatchOfAnotherOrganizationMovesNothing() {
        TournamentId id = startedTournament(4);
        List<TournamentMatch> semifinals = firstRound(id);
        String foreign = played(semifinals.get(0), Side.RED, UUID.randomUUID())
                .replace(ORG_A.value().toString(), ORG_B.value().toString());
        clearInvocations(repository);

        BROKER.publish(foreign);
        BROKER.publish(played(semifinals.get(1), Side.BLUE, UUID.randomUUID()));

        awaitRecorded(id, semifinals.get(1), Side.BLUE);
        assertThat(match(id, semifinals.get(0)).outcome()).isNull();
        verify(repository, times(1)).save(any());
    }

    @Test
    void theSameMatchTwiceIsStoredOnce() {
        TournamentId id = startedTournament(4);
        List<TournamentMatch> semifinals = firstRound(id);
        String first = played(semifinals.get(0), Side.RED, UUID.randomUUID());
        clearInvocations(repository);

        BROKER.publish(first);
        BROKER.publish(first);
        BROKER.publish(played(semifinals.get(1), Side.BLUE, UUID.randomUUID()));

        awaitRecorded(id, semifinals.get(1), Side.BLUE);
        verify(repository, times(2)).save(any());
    }
}
