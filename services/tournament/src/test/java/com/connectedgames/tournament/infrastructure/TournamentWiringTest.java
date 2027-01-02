package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL_TABLE;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.AppFixtures.tableFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.AppFixtures;
import com.connectedgames.tournament.application.TournamentNotFoundException;
import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.ChooseTablesUseCase;
import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.application.port.in.MatchFilter;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.application.port.in.TournamentFilter;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TournamentWiringTest {

    private static final Page ALL = new Page(100, 0);

    @TestConfiguration(proxyBeanMethods = false)
    static class Games {

        @Bean
        @Primary
        GameTypeCatalog stubCatalog() {
            return id -> {
                if (id.equals(CHESS)) {
                    return OptionalInt.of(1);
                }
                if (id.equals(FOOSBALL)) {
                    return OptionalInt.of(2);
                }
                return OptionalInt.empty();
            };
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
    }

    @Autowired
    private ManageTournamentUseCase tournaments;
    @Autowired
    private ManageRegistrationsUseCase registrations;
    @Autowired
    private RecordResultUseCase results;
    @Autowired
    private ApplyMatchCompletedUseCase completed;
    @Autowired
    private QueryTournamentsUseCase queries;
    @Autowired
    private ChooseTablesUseCase tables;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoSpyBean
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
    }

    private NewTournament request(GameTypeId game, Integer max) {
        return new NewTournament(ORG_A, Set.of(VENUE), game, "Winter cup", "Fall classic",
                new SingleEliminationSpec(Seeding.MANUAL, false), ScoringPolicy.DEFAULT, 2, max, null, null);
    }

    private TournamentId openTournament(Integer max) {
        Tournament draft = tournaments.create(MANAGER_A, request(CHESS, max));
        tournaments.publish(MANAGER_A, draft.id());
        return draft.id();
    }

    private TournamentId startedTournament(int players) {
        TournamentId id = openTournament(null);
        for (int index = 1; index <= players; index++) {
            registrations.register(playerCaller(index), id, new NewRegistration("Player " + index, null));
        }
        tournaments.start(MANAGER_A, id);
        return id;
    }

    private TournamentMatch onTable(TournamentId id, TournamentMatch match) {
        return tables.putOnTable(MANAGER_A, id, match.id(), tableFor(CHESS));
    }

    private static CompletedMatch played(TournamentMatch match, Side winner, long number) {
        MatchTable table = tableFor(CHESS);
        return new CompletedMatch(ORG_A, table.venueId(), table.tableId(), CHESS, new MatchId(new UUID(30, number)),
                match.id(), false, winner, match.red().id(), match.blue().id(), 5, 2,
                Instant.parse("2026-11-29T10:00:00Z"));
    }

    @Test
    void theUseCasesAreTransactionalProxies() {
        assertThat(AopUtils.isAopProxy(tournaments)).isTrue();
        assertThat(AopUtils.isAopProxy(registrations)).isTrue();
        assertThat(AopUtils.isAopProxy(results)).isTrue();
        assertThat(AopUtils.isAopProxy(completed)).isTrue();
        assertThat(AopUtils.isAopProxy(queries)).isTrue();
        assertThat(AopUtils.isAopProxy(tables)).isTrue();
    }

    @Test
    void readsRunInReadOnlyTransactionsAndWritesDoNot() {
        TournamentId id = openTournament(null);

        clearInvocations(transactionManager);
        queries.get(MANAGER_A, id);
        assertThat(firstTransaction().isReadOnly()).isTrue();

        clearInvocations(transactionManager);
        registrations.register(playerCaller(1), id, new NewRegistration("Player 1", null));
        assertThat(firstTransaction().isReadOnly()).isFalse();
    }

    private TransactionDefinition firstTransaction() {
        ArgumentCaptor<TransactionDefinition> captor = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager, atLeastOnce()).getTransaction(captor.capture());
        return captor.getAllValues().get(0);
    }

    @Test
    void aTournamentGoesThroughItsWholeLife() {
        Instant before = Instant.now();
        Tournament draft = tournaments.create(MANAGER_A, request(CHESS, 4));
        TournamentId id = draft.id();
        assertThat(draft.setup().squadSize()).isEqualTo(1);
        assertThatThrownBy(() -> queries.get(MANAGER_B, id)).isInstanceOf(TournamentNotFoundException.class);
        assertThat(queries.get(MANAGER_A, id).status()).isEqualTo(TournamentStatus.DRAFT);

        tournaments.publish(MANAGER_A, id);
        for (int index = 1; index <= 4; index++) {
            registrations.register(playerCaller(index), id, new NewRegistration("Player " + index, null));
        }
        assertThat(queries.registrations(playerCaller(1), id, ALL)).hasSize(4);
        assertThat(queries.registrations(playerCaller(1), id, ALL))
                .allSatisfy(registration -> assertThat(registration.registeredAt())
                        .isBetween(before, Instant.now()));
        assertThat(queries.list(playerCaller(1), new TournamentFilter(null, null, null, null, true, ALL)))
                .extracting(Tournament::id).containsExactly(id);

        tournaments.start(MANAGER_A, id);
        List<TournamentMatch> semifinals = queries.matches(MANAGER_A, id,
                new MatchFilter(1, TournamentMatchStatus.READY, null, null, ALL));
        assertThat(semifinals).hasSize(2);
        assertThat(onTable(id, semifinals.get(0)).table()).isEqualTo(tableFor(CHESS));
        assertThat(queries.matches(MANAGER_A, id, new MatchFilter(null, null, null, VENUE, ALL)))
                .extracting(TournamentMatch::id).containsExactly(semifinals.get(0).id());

        CompletedMatch event = played(semifinals.get(0), Side.RED, 1);
        assertThat(completed.apply(event)).isEqualTo(new MatchCompletedResult.Applied(id));
        assertThat(completed.apply(event)).isEqualTo(new MatchCompletedResult.Unchanged(id));
        assertThat(queries.match(MANAGER_A, id, semifinals.get(0).id()).outcome().playedAt())
                .isEqualTo(tableFor(CHESS));
        results.record(MANAGER_A, id, semifinals.get(1).id(), new ManualResult(Side.BLUE, 1, 5));

        TournamentMatch decider = queries.matches(MANAGER_A, id,
                new MatchFilter(2, TournamentMatchStatus.READY, null, null, ALL)).get(0);
        results.record(MANAGER_A, id, decider.id(), new ManualResult(Side.RED, 5, 3));

        Tournament done = queries.get(MANAGER_A, id);
        assertThat(done.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(done.completedAt()).isBetween(before, Instant.now());
        assertThat(queries.match(MANAGER_A, id, decider.id()).outcome().completedAt())
                .isBetween(before, Instant.now());
        assertThat(queries.standings(MANAGER_A, id).get(0).entrant().id()).isEqualTo(decider.red().id());
    }

    @Test
    void theGameTypeOfTheCatalogDecidesTheSizeOfTheSquads() {
        Tournament squads = tournaments.create(MANAGER_A, request(FOOSBALL, null));

        assertThat(squads.setup().squadSize()).isEqualTo(2);
        assertThatThrownBy(() -> tournaments.create(MANAGER_A, request(new GameTypeId(new UUID(11, 9)), null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(queries.list(MANAGER_A, new TournamentFilter(null, null, null, null, false, ALL))).hasSize(1);
    }

    @Test
    void onlyThePlayersThatFitTakeTheSeats() throws Exception {
        TournamentId id = openTournament(3);

        List<String> outcomes = runTogether(8, index -> {
            try {
                registrations.register(playerCaller(index), id, new NewRegistration("Player " + index, null));
                return "registered";
            } catch (TournamentConflictException e) {
                return e.getMessage();
            }
        });

        assertThat(outcomes.stream().filter("registered"::equals)).hasSize(3);
        assertThat(outcomes.stream().filter("The tournament is full"::equals)).hasSize(5);
        assertThat(queries.registrations(MANAGER_A, id, ALL)).hasSize(3);
        assertThat(jdbc.queryForObject("select count(*) from tournament.registration", Integer.class)).isEqualTo(3);
    }

    @Test
    void theSameMatchCompletedAtTheSameTimeIsAppliedOnce() throws Exception {
        Instant before = Instant.now();
        TournamentId id = startedTournament(2);
        TournamentMatch decider = queries.matches(MANAGER_A, id, new MatchFilter(null, null, null, null, ALL)).get(0);
        onTable(id, decider);
        CompletedMatch event = played(decider, Side.RED, 7);

        List<MatchCompletedResult> outcomes = runTogether(6, index -> completed.apply(event));

        assertThat(outcomes.stream().filter(MatchCompletedResult.Applied.class::isInstance)).hasSize(1);
        assertThat(outcomes.stream().filter(MatchCompletedResult.Unchanged.class::isInstance)).hasSize(5);
        Tournament done = queries.get(MANAGER_A, id);
        assertThat(done.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(done.completedAt()).isBetween(before, Instant.now());
    }

    @Test
    void aTableTheCatalogRefusesRollsBackAndLeavesTheMatchOnItsTable() {
        TournamentId id = startedTournament(2);
        TournamentMatch decider = onTable(id, queries.matches(MANAGER_A, id,
                new MatchFilter(null, null, null, null, ALL)).get(0));
        MatchTable foosball = new MatchTable(VENUE, FOOSBALL_TABLE);
        clearInvocations(transactionManager);

        assertThatThrownBy(() -> tables.putOnTable(MANAGER_A, id, decider.id(), foosball))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("game");

        assertThat(firstTransaction().isReadOnly()).isFalse();
        verify(transactionManager).rollback(any());
        assertThat(queries.match(MANAGER_A, id, decider.id()).table()).isEqualTo(tableFor(CHESS));
        assertThat(jdbc.queryForObject("select table_id from tournament.tournament_match where id = ?", UUID.class,
                decider.id().value())).isEqualTo(tableFor(CHESS).tableId().value());
    }

    private <T> List<T> runTogether(int threads, java.util.function.IntFunction<T> work) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int index = 1; index <= threads; index++) {
                int number = index;
                Callable<T> task = () -> {
                    go.await();
                    return work.apply(number);
                };
                futures.add(executor.submit(task));
            }
            go.countDown();
            List<T> outcomes = new ArrayList<>();
            for (Future<T> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }
}
