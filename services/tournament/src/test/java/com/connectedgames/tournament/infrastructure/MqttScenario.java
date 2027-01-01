package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.AppFixtures.tableFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.integration.mqtt.event.MqttSubscribedEvent;
import org.springframework.jdbc.core.JdbcTemplate;

import com.connectedgames.tournament.application.AppFixtures;
import com.connectedgames.tournament.application.port.in.ChooseTablesUseCase;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;

abstract class MqttScenario {

    protected static final MatchTable OTHER_TABLE = new MatchTable(VENUE, new TableId(new UUID(14, 9)));

    static class Subscriptions {
        final AtomicInteger count = new AtomicInteger();

        @EventListener
        void on(MqttSubscribedEvent event) {
            count.incrementAndGet();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Doubles {

        @Bean
        @Primary
        GameTypeCatalog stubCatalog() {
            return id -> OptionalInt.of(1);
        }

        @Bean
        @Primary
        VenueCatalog stubVenues() {
            return AppFixtures::ownerOf;
        }

        @Bean
        @Primary
        TableCatalog stubTables() {
            return AppFixtures::gameOf;
        }

        @Bean
        Subscriptions subscriptions() {
            return new Subscriptions();
        }
    }

    @Autowired
    protected Subscriptions subscriptions;
    @Autowired
    protected ManageTournamentUseCase tournaments;
    @Autowired
    protected ManageRegistrationsUseCase registrations;
    @Autowired
    protected QueryTournamentsUseCase queries;
    @Autowired
    protected ChooseTablesUseCase tables;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
    }

    protected void awaitSubscription(int times) {
        await().atMost(Duration.ofSeconds(60)).until(() -> subscriptions.count.get() >= times);
    }

    protected TournamentId startedTournament(int players) {
        Tournament draft = tournaments.create(MANAGER_A, new NewTournament(ORG_A, Set.of(VENUE), CHESS, "Winter cup", null,
                new SingleEliminationSpec(Seeding.MANUAL, false), ScoringPolicy.DEFAULT, 2, null, null, null));
        tournaments.publish(MANAGER_A, draft.id());
        for (int index = 1; index <= players; index++) {
            registrations.register(playerCaller(index), draft.id(), new NewRegistration("Player " + index, null));
        }
        tournaments.start(MANAGER_A, draft.id());
        queries.get(MANAGER_A, draft.id()).bracket().matches().stream()
                .filter(match -> match.status() == TournamentMatchStatus.READY)
                .forEach(match -> tables.putOnTable(MANAGER_A, draft.id(), match.id(), tableFor(CHESS)));
        return draft.id();
    }

    protected List<TournamentMatch> firstRound(TournamentId id) {
        return queries.get(MANAGER_A, id).bracket().matches().stream().filter(match -> match.round() == 1).toList();
    }

    protected TournamentMatch match(TournamentId id, TournamentMatch wanted) {
        return queries.get(MANAGER_A, id).bracket().find(wanted.id()).orElseThrow();
    }

    protected void awaitRecorded(TournamentId id, TournamentMatch wanted, Side winner) {
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            TournamentMatch found = match(id, wanted);
            assertThat(found.outcome()).isNotNull();
            assertThat(found.outcome().winnerSide()).isEqualTo(winner);
        });
    }

    protected static String played(TournamentMatch match, Side winner, UUID matchId) {
        return played(match, winner, matchId, match.table());
    }

    protected static String played(TournamentMatch match, Side winner, UUID matchId, MatchTable table) {
        return """
                {"eventId":"%s","tenantId":"%s","venueId":"%s","tableId":"%s","matchId":"%s","gameTypeId":"%s",
                 "tournamentMatchId":"%s","mode":"INDIVIDUAL","pointsToWin":5,"startedAt":"2026-11-29T09:50:00Z",
                 "endedAt":"2026-11-29T10:00:00Z","reason":"SCORE_REACHED","winnerSide":"%s",
                 "sides":[{"side":"RED","participantId":"%s","displayName":"R","score":%d},
                          {"side":"BLUE","participantId":"%s","displayName":"B","score":%d}],
                 "points":[{"seq":1,"side":"RED","occurredAt":"2026-11-29T09:51:00Z"}]}
                """.formatted(UUID.randomUUID(), ORG_A.value(), table.venueId().value(), table.tableId().value(),
                matchId, CHESS.value(), match.id().value(), winner, match.red().id().value(),
                winner == Side.RED ? 5 : 2, match.blue().id().value(), winner == Side.BLUE ? 5 : 2);
    }
}
