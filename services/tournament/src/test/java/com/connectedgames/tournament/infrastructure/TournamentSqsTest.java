package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.services.sqs.SqsClient;

import com.connectedgames.tournament.Moto;
import com.connectedgames.tournament.MotoTestConfiguration;
import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.ForbiddenException;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.match.TournamentMatch;

@SpringBootTest
@ActiveProfiles("aws")
@Import({TestcontainersConfiguration.class, MotoTestConfiguration.class, MqttScenario.Doubles.class})
class TournamentSqsTest extends MqttScenario {

    private static final Page FIRST = new Page(20, 0);

    @Autowired
    private ApplicationContext context;
    @Autowired
    private GenericContainer<?> motoContainer;
    @MockitoSpyBean
    private TournamentRepository repository;

    private SqsClient sqs;

    @BeforeEach
    void connect() {
        sqs = Moto.sqs(motoContainer);
    }

    private void send(String body) {
        Moto.send(sqs, Moto.QUEUE, body);
    }

    @Test
    void onAwsTournamentDoesNotConnectToTheBroker() {
        assertThat(context.getBeansOfType(MqttPahoMessageDrivenChannelAdapter.class)).isEmpty();
    }

    @Test
    void aClosedMatchInTheQueueMovesTheBracketForward() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();

        send(played(semifinal, Side.RED, UUID.randomUUID()));

        awaitRecorded(id, semifinal, Side.RED);
        await().atMost(Duration.ofSeconds(10)).until(() -> Moto.left(sqs, Moto.QUEUE) == 0);
    }

    @Test
    void bothSemifinalsAtOnceAreRecorded() {
        TournamentId id = startedTournament(4);
        List<TournamentMatch> semifinals = firstRound(id);

        send(played(semifinals.get(0), Side.RED, UUID.randomUUID()));
        send(played(semifinals.get(1), Side.BLUE, UUID.randomUUID()));

        awaitRecorded(id, semifinals.get(0), Side.RED);
        awaitRecorded(id, semifinals.get(1), Side.BLUE);
    }

    @Test
    void aMessageThatCannotBeStoredComesBackAfterTheVisibilityTimeout() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();
        clearInvocations(repository);
        doThrow(new QueryTimeoutException("database is busy")).doCallRealMethod().when(repository).save(any());

        send(played(semifinal, Side.BLUE, UUID.randomUUID()));

        awaitRecorded(id, semifinal, Side.BLUE);
        verify(repository, times(2)).save(any());
        assertThat(Moto.left(sqs, Moto.DEAD_LETTERS)).isZero();
    }

    @Test
    void anUnreadableMessageIsKeptInTheDeadLetterQueueAndDoesNotStopTheNextOne() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();

        send("not json");
        send(played(semifinal, Side.RED, UUID.randomUUID()));

        awaitRecorded(id, semifinal, Side.RED);
        await().atMost(Duration.ofSeconds(20)).until(() -> Moto.left(sqs, Moto.DEAD_LETTERS) == 1);
        await().atMost(Duration.ofSeconds(10)).until(() -> Moto.left(sqs, Moto.QUEUE) == 0);
    }

    @Test
    void aResultFromAnotherTableInTheQueueIsKeptAsRejectedAndLeavesTheQueue() {
        TournamentId id = startedTournament(4);
        TournamentMatch semifinal = firstRound(id).getFirst();
        UUID elsewhere = UUID.randomUUID();

        send(played(semifinal, Side.RED, elsewhere, OTHER_TABLE));

        await().atMost(Duration.ofSeconds(60)).until(() -> !queries.rejectedResults(MANAGER_A, id, FIRST).isEmpty());
        assertThat(queries.rejectedResults(MANAGER_A, id, FIRST)).singleElement().satisfies(rejected -> {
            assertThat(rejected.matchId()).isEqualTo(new MatchId(elsewhere));
            assertThat(rejected.tournamentMatchId()).isEqualTo(semifinal.id());
            assertThat(rejected.reason()).isEqualTo(RejectionReason.OTHER_TABLE);
            assertThat(rejected.venueId()).isEqualTo(OTHER_TABLE.venueId());
            assertThat(rejected.tableId()).isEqualTo(OTHER_TABLE.tableId());
        });
        assertThat(match(id, semifinal).outcome()).isNull();
        await().atMost(Duration.ofSeconds(10)).until(() -> Moto.left(sqs, Moto.QUEUE) == 0);
        assertThatThrownBy(() -> queries.rejectedResults(playerCaller(1), id, FIRST))
                .isInstanceOf(ForbiddenException.class);
    }
}
