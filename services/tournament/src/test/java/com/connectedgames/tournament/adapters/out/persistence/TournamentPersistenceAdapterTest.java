package com.connectedgames.tournament.adapters.out.persistence;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL_TABLE;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.draft;
import static com.connectedgames.tournament.application.AppFixtures.elimination;
import static com.connectedgames.tournament.application.AppFixtures.member;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.participant;
import static com.connectedgames.tournament.application.AppFixtures.roundRobin;
import static com.connectedgames.tournament.application.AppFixtures.solo;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentSetup;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, TournamentPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TournamentPersistenceAdapterTest {

    @Autowired
    private TournamentPersistenceAdapter adapter;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactions;

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from tournament." + table, Integer.class);
    }

    private static Tournament withScoring(Tournament draft, ScoringPolicy scoring) {
        return draft.reconfigure(new TournamentSetup(CHESS, 1, elimination(Seeding.MANUAL, false), scoring));
    }

    private static Tournament withThirdPlace(Tournament draft) {
        return draft.reconfigure(
                new TournamentSetup(CHESS, 1, elimination(Seeding.MANUAL, true), ScoringPolicy.DEFAULT));
    }

    private static List<TournamentMatch> ready(Tournament tournament) {
        return tournament.bracket().matches().stream()
                .filter(match -> match.status() == TournamentMatchStatus.READY)
                .toList();
    }

    private Map<String, Object> tableColumns(TournamentMatch match) {
        return jdbc.queryForMap("select table_venue_id, table_id, played_venue_id, played_table_id "
                + "from tournament.tournament_match where id = ?", match.id().value());
    }

    private static Tournament playedOut(Tournament tournament) {
        Tournament current = tournament;
        int turn = 0;
        while (current.status() == TournamentStatus.IN_PROGRESS) {
            TournamentMatch next = current.bracket().matches().stream()
                    .filter(match -> match.status() == TournamentMatchStatus.READY)
                    .findFirst()
                    .orElseThrow();
            turn++;
            Outcome outcome = new Outcome(Side.RED, 2, 1, ResultSource.MANUAL, null, NOW.plusSeconds(1000L + turn));
            current = current.recordResult(next.id(), outcome, NOW.plusSeconds(1000L + turn));
        }
        return current;
    }

    @Test
    void theScoringKeepsTheScaleOfItsPoints() {
        ScoringPolicy scoring = new ScoringPolicy(new BigDecimal("3"), new BigDecimal("0.5"),
                new BigDecimal("0.00"), List.of());
        Tournament tournament = withScoring(draft(1, ORG_A, CHESS), scoring);

        adapter.save(tournament);

        ScoringPolicy stored = adapter.findById(tournament.id()).orElseThrow().setup().scoring();
        assertThat(stored).isEqualTo(scoring);
        assertThat(stored.draw()).isEqualTo(new BigDecimal("0.5"));
        assertThat(stored.loss()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void theTiebreakersKeepTheirOrderWhenTheyChange() {
        Tournament draft = draft(1, ORG_A, CHESS);
        adapter.save(withScoring(draft, new ScoringPolicy(BigDecimal.valueOf(3), BigDecimal.ONE, BigDecimal.ZERO,
                List.of(Tiebreaker.WINS, Tiebreaker.SCORE_FOR, Tiebreaker.BUCHHOLZ))));
        Tournament reordered = withScoring(draft, new ScoringPolicy(BigDecimal.valueOf(3), BigDecimal.ONE,
                BigDecimal.ZERO, List.of(Tiebreaker.BUCHHOLZ, Tiebreaker.WINS)));

        adapter.save(reordered);

        assertThat(adapter.findById(draft.id()).orElseThrow().setup().scoring().tiebreakers())
                .containsExactly(Tiebreaker.BUCHHOLZ, Tiebreaker.WINS);
        assertThat(count("tournament_tiebreaker")).isEqualTo(2);
    }

    @Test
    void registrationsMadeAtTheSameInstantKeepTheirOrder() {
        Tournament tournament = open(1, ORG_A, CHESS);
        for (int index : new int[] {5, 2, 9, 1, 7}) {
            tournament = tournament.register(new Registration(new RegistrationId(new UUID(21, index)),
                    participant(index), "Player " + index, List.of(member(index)), null, NOW), NOW);
        }

        adapter.save(tournament);

        assertThat(adapter.findById(tournament.id()).orElseThrow().registrations())
                .containsExactlyElementsOf(tournament.registrations());
    }

    @Test
    void withdrawingDeletesTheRowsOfTheRegistration() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1, 2, 3);
        adapter.save(tournament);

        Tournament withdrawn = tournament.withdraw(solo(2).id());
        adapter.save(withdrawn);

        assertThat(adapter.findById(tournament.id())).contains(withdrawn);
        assertThat(count("registration")).isEqualTo(2);
        assertThat(count("registration_member")).isEqualTo(2);
    }

    @Test
    void aWithdrawnPlayerCanRegisterAgain() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1, 2);
        adapter.save(tournament);
        adapter.save(tournament.withdraw(solo(1).id()));

        Registration again = new Registration(new RegistrationId(new UUID(21, 91)), participant(1), "Player 1",
                List.of(member(1)), null, NOW.plusSeconds(60));
        Tournament registered = adapter.findById(tournament.id()).orElseThrow().register(again, NOW.plusSeconds(60));
        adapter.save(registered);

        assertThat(adapter.findById(tournament.id())).contains(registered);
        assertThat(count("registration")).isEqualTo(2);
    }

    @Test
    void aSeedIsUpdatedWithoutRewritingTheRegistration() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1, 2, 3);
        adapter.save(tournament);

        Tournament seeded = tournament.seed(solo(3).id(), 1).seed(solo(1).id(), 2);
        adapter.save(seeded);

        assertThat(adapter.findById(tournament.id())).contains(seeded);
        assertThat(jdbc.queryForObject("select seed from tournament.registration where id = ?", Integer.class,
                solo(3).id().value())).isEqualTo(1);
    }

    @Test
    void everyKindOfResultComesBack() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4, 5, 6), 100);
        List<TournamentMatch> ready = tournament.bracket().matches().stream()
                .filter(match -> match.status() == TournamentMatchStatus.READY)
                .toList();
        Tournament played = tournament
                .recordResult(ready.get(0).id(),
                        new Outcome(Side.RED, 3, 1, ResultSource.MANUAL, null, NOW.plusSeconds(500)),
                        NOW.plusSeconds(500))
                .recordResult(ready.get(1).id(),
                        new Outcome(Side.BLUE, 1, 3, ResultSource.MATCH, new MatchId(new UUID(30, 1)),
                                NOW.plusSeconds(600)),
                        NOW.plusSeconds(600));

        adapter.save(tournament);
        adapter.save(played);

        assertThat(adapter.findById(tournament.id())).contains(played);
        assertThat(jdbc.queryForList("select distinct result_source from tournament.tournament_match "
                + "where result_source is not null", String.class))
                .containsExactlyInAnyOrder("BYE", "MANUAL", "MATCH");
    }

    @Test
    void aCompletedTournamentWithThirdPlaceComesBack() {
        Tournament draft = draft(1, ORG_A, CHESS).reconfigure(new TournamentSetup(CHESS, 1,
                elimination(Seeding.MANUAL, true), ScoringPolicy.DEFAULT));
        Tournament completed = playedOut(started(withPlayers(draft.publish(), 1, 2, 3, 4, 5, 6, 7, 8), 100));

        adapter.save(completed);

        assertThat(completed.status()).isEqualTo(TournamentStatus.COMPLETED);
        assertThat(adapter.findById(completed.id())).contains(completed);
        assertThat(count("tournament_match")).isEqualTo(8);
    }

    @Test
    void deletingAStartedTournamentDeletesEverythingItOwns() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4, 5), 100);
        adapter.save(tournament);

        adapter.delete(tournament.id());

        assertThat(count("tournament")).isZero();
        assertThat(count("tournament_tiebreaker")).isZero();
        assertThat(count("registration")).isZero();
        assertThat(count("registration_member")).isZero();
        assertThat(count("tournament_match")).isZero();
    }

    @Test
    void theDatabaseRefusesTheSameParticipantTwiceInATournament() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1);
        adapter.save(tournament);

        assertThatThrownBy(() -> jdbc.update("insert into tournament.registration "
                + "(id, tournament_id, position, participant_id, display_name, registered_at) "
                + "values (?, ?, 1, ?, 'Other', now())", new UUID(21, 77), tournament.id().value(),
                participant(1).value())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesTheSamePlayerTwiceInATournament() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1);
        adapter.save(tournament);
        UUID other = new UUID(21, 77);
        jdbc.update("insert into tournament.registration "
                + "(id, tournament_id, position, participant_id, display_name, registered_at) "
                + "values (?, ?, 1, 'someone-else', 'Other', now())", other, tournament.id().value());

        assertThatThrownBy(() -> jdbc.update("insert into tournament.registration_member "
                + "(registration_id, tournament_id, position, player_id, display_name) values (?, ?, 0, ?, 'Dup')",
                other, tournament.id().value(), member(1).playerId().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAMemberOfAnotherTournament() {
        Tournament first = withPlayers(open(1, ORG_A, CHESS), 1);
        Tournament second = open(2, ORG_A, CHESS);
        adapter.save(first);
        adapter.save(second);

        assertThatThrownBy(() -> jdbc.update("insert into tournament.registration_member "
                + "(registration_id, tournament_id, position, player_id, display_name) values (?, ?, 1, ?, 'Stray')",
                solo(1).id().value(), second.id().value(), new UUID(2, 55)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAResultFromAMatchWithoutItsMatchId() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        adapter.save(tournament);

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match "
                + "set result_source = 'MATCH', winner_side = 'RED', red_score = 1, blue_score = 0, "
                + "completed_at = now() where id = ?", tournament.bracket().matches().get(0).id().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAMatchThatAdvancesToAnotherTournament() {
        Tournament first = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4), 100);
        Tournament second = started(withPlayers(open(2, ORG_A, CHESS), 5, 6, 7, 8), 200);
        adapter.save(first);
        adapter.save(second);

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match "
                + "set winner_goes_to_match_id = ?, winner_goes_to_side = 'RED' where id = ?",
                second.bracket().matches().get(0).id().value(), first.bracket().matches().get(0).id().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void everyDetailOfATournamentComesBack() {
        ScoringPolicy scoring = new ScoringPolicy(BigDecimal.valueOf(2), new BigDecimal("1.5"), BigDecimal.ONE,
                List.of(Tiebreaker.HEAD_TO_HEAD, Tiebreaker.WINS));
        TournamentDetails details = new TournamentDetails("Winter cup", "Fall classic", Set.of(VENUE, VENUE_A2),
                NOW.plusSeconds(7 * 86400), NOW.plusSeconds(5 * 86400), 4, 16);
        TournamentSetup setup = new TournamentSetup(FOOSBALL, 2, elimination(Seeding.RANDOM, true), scoring);
        Tournament tournament = Tournament.draft(new TournamentId(new UUID(20, 7)), ORG_A, details, setup, NOW);

        adapter.save(tournament);

        assertThat(adapter.findById(tournament.id())).contains(tournament);
    }

    @Test
    void theOrderOfRegistrationsAndMatchesIsStoredInThePositionColumn() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 4, 2, 9, 1, 7), 100);

        adapter.save(tournament);

        for (int index = 0; index < tournament.registrations().size(); index++) {
            assertThat(jdbc.queryForObject("select position from tournament.registration where id = ?",
                    Integer.class, tournament.registrations().get(index).id().value())).isEqualTo(index);
        }
        for (int index = 0; index < tournament.bracket().matches().size(); index++) {
            assertThat(jdbc.queryForObject("select position from tournament.tournament_match where id = ?",
                    Integer.class, tournament.bracket().matches().get(index).id().value())).isEqualTo(index);
        }
    }

    @Test
    void thePositionsCloseTheGapWhenARegistrationLeaves() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1, 2, 3);
        adapter.save(tournament);

        adapter.save(tournament.withdraw(solo(1).id()));

        assertThat(jdbc.queryForList("select id from tournament.registration order by position", UUID.class))
                .containsExactly(solo(2).id().value(), solo(3).id().value());
        assertThat(jdbc.queryForList("select position from tournament.registration order by position",
                Integer.class)).containsExactly(0, 1);
    }

    @Test
    void aFullTournamentComesBack() {
        int[] players = IntStream.rangeClosed(1, 128).toArray();
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), players), 1000);

        adapter.save(tournament);

        assertThat(adapter.findById(tournament.id())).contains(tournament);
        assertThat(count("registration")).isEqualTo(128);
        assertThat(count("tournament_match")).isEqualTo(127);
    }

    @Test
    void theDatabaseRefusesALoserWhoGoesToAnotherTournament() {
        Tournament first = started(withPlayers(withThirdPlace(draft(1, ORG_A, CHESS)).publish(), 1, 2, 3, 4), 100);
        Tournament second = started(withPlayers(open(2, ORG_A, CHESS), 5, 6, 7, 8), 200);
        adapter.save(first);
        adapter.save(second);
        TournamentMatch semifinal = first.bracket().matches().stream()
                .filter(match -> match.loserGoesTo() != null)
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match "
                + "set loser_goes_to_match_id = ? where id = ?",
                second.bracket().matches().get(0).id().value(), semifinal.id().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aTournamentLockedForUpdateMakesTheOthersWait() throws Exception {
        Tournament tournament = open(1, ORG_A, CHESS);
        adapter.save(tournament);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                adapter.findByIdForUpdate(tournament.id());
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                jdbc.execute("set local lock_timeout = '300ms'");
                adapter.findByIdForUpdate(tournament.id());
            })).isInstanceOf(DataAccessException.class);

            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            assertThat(adapter.findByIdForUpdate(tournament.id())).contains(tournament);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void lockingByMatchLocksTheWholeTournament() throws Exception {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        adapter.save(tournament);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                adapter.findByTournamentMatchIdForUpdate(tournament.bracket().matches().get(0).id());
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                jdbc.execute("set local lock_timeout = '300ms'");
                adapter.findByIdForUpdate(tournament.id());
            })).isInstanceOf(DataAccessException.class);

            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void aReadDoesNotWaitForALockedTournament() throws Exception {
        Tournament tournament = open(1, ORG_A, CHESS);
        adapter.save(tournament);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                adapter.findByIdForUpdate(tournament.id());
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            assertThat(adapter.findById(tournament.id())).contains(tournament);

            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void aRoundRobinStoresItsLegsAndASingleEliminationStoresNone() {
        adapter.save(roundRobin(1, ORG_A, CHESS, 2));
        adapter.save(draft(2, ORG_A, CHESS));

        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "select format, legs, seeding, third_place_match from tournament.tournament order by name");

        assertThat(rows.get(0)).containsEntry("format", "ROUND_ROBIN").containsEntry("legs", 2)
                .containsEntry("seeding", "RANDOM").containsEntry("third_place_match", false);
        assertThat(rows.get(1)).containsEntry("format", "SINGLE_ELIMINATION").containsEntry("legs", null);
    }

    @Test
    void theDatabaseRefusesLegsThatDoNotMatchTheFormat() {
        Tournament round = roundRobin(1, ORG_A, CHESS, 2);
        Tournament elimination = draft(2, ORG_A, CHESS);
        adapter.save(round);
        adapter.save(elimination);

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament set legs = null where id = ?",
                round.id().value())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update tournament.tournament set legs = 3 where id = ?",
                round.id().value())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update tournament.tournament set legs = 0 where id = ?",
                round.id().value())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update tournament.tournament set legs = 1 where id = ?",
                elimination.id().value())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseKnowsOnlyTheFormatsOfTheService() {
        Tournament round = roundRobin(1, ORG_A, CHESS, 1);
        Tournament elimination = draft(2, ORG_A, CHESS);
        adapter.save(round);
        adapter.save(elimination);

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament set format = 'SWISS' where id = ?",
                round.id().value())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update tournament.tournament set format = 'SWISS' where id = ?",
                elimination.id().value())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aMatchPutOnATableComesBackWithItsTable() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4), 100);
        TournamentMatch match = ready(tournament).get(0);
        adapter.save(tournament);

        Tournament onTable = tournament.putOnTable(match.id(), new MatchTable(VENUE, TABLE));
        adapter.save(onTable);

        Tournament stored = adapter.findById(tournament.id()).orElseThrow();
        assertThat(stored).isEqualTo(onTable);
        assertThat(stored.bracket().find(match.id()).orElseThrow().table()).isEqualTo(new MatchTable(VENUE, TABLE));
        assertThat(stored.bracket().find(ready(tournament).get(1).id()).orElseThrow().table()).isNull();
        assertThat(tableColumns(match)).containsEntry("table_venue_id", VENUE.value())
                .containsEntry("table_id", TABLE.value()).containsEntry("played_venue_id", null)
                .containsEntry("played_table_id", null);
    }

    @Test
    void aMatchMovedToAnotherTableKeepsOnlyTheNewOne() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        TournamentMatch match = ready(tournament).get(0);
        Tournament first = tournament.putOnTable(match.id(), new MatchTable(VENUE, TABLE));
        adapter.save(first);

        Tournament moved = first.putOnTable(match.id(), new MatchTable(VENUE, FOOSBALL_TABLE));
        adapter.save(moved);

        assertThat(adapter.findById(tournament.id())).contains(moved);
        assertThat(tableColumns(match)).containsEntry("table_venue_id", VENUE.value())
                .containsEntry("table_id", FOOSBALL_TABLE.value());
    }

    @Test
    void aMatchTakenOffItsTableComesBackWithoutIt() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        TournamentMatch match = ready(tournament).get(0);
        Tournament onTable = tournament.putOnTable(match.id(), new MatchTable(VENUE, TABLE));
        adapter.save(onTable);

        Tournament freed = onTable.freeTable(match.id());
        adapter.save(freed);

        assertThat(adapter.findById(tournament.id())).contains(freed);
        assertThat(adapter.findById(tournament.id()).orElseThrow().bracket().find(match.id()).orElseThrow().table())
                .isNull();
        assertThat(tableColumns(match)).containsEntry("table_venue_id", null).containsEntry("table_id", null);
    }

    @Test
    void aResultKeepsTheTableWhereItWasPlayed() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4), 100);
        TournamentMatch fromHub = ready(tournament).get(0);
        TournamentMatch byHand = ready(tournament).get(1);
        MatchTable table = new MatchTable(VENUE, TABLE);
        MatchTable other = new MatchTable(VENUE, FOOSBALL_TABLE);
        Tournament played = tournament.putOnTable(fromHub.id(), table).putOnTable(byHand.id(), other)
                .recordResult(fromHub.id(), new Outcome(Side.RED, 3, 1, ResultSource.MATCH,
                        new MatchId(new UUID(30, 1)), NOW.plusSeconds(500), table), NOW.plusSeconds(500))
                .recordResult(byHand.id(), new Outcome(Side.BLUE, 0, 2, ResultSource.MANUAL, null,
                        NOW.plusSeconds(600), other), NOW.plusSeconds(600));
        adapter.save(tournament);

        adapter.save(played);

        Tournament stored = adapter.findById(tournament.id()).orElseThrow();
        assertThat(stored).isEqualTo(played);
        TournamentMatch storedFromHub = stored.bracket().find(fromHub.id()).orElseThrow();
        assertThat(storedFromHub.table()).isEqualTo(table);
        assertThat(storedFromHub.outcome().playedAt()).isEqualTo(table);
        assertThat(stored.bracket().find(byHand.id()).orElseThrow().outcome().playedAt()).isEqualTo(other);
        assertThat(tableColumns(fromHub)).containsEntry("table_venue_id", VENUE.value())
                .containsEntry("table_id", TABLE.value()).containsEntry("played_venue_id", VENUE.value())
                .containsEntry("played_table_id", TABLE.value());
        assertThat(tableColumns(byHand)).containsEntry("played_table_id", FOOSBALL_TABLE.value());
    }

    @Test
    void aResultByHandWithoutATableHasNoPlaceWherePlayed() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        TournamentMatch match = ready(tournament).get(0);
        Tournament played = tournament.recordResult(match.id(),
                new Outcome(Side.RED, 2, 0, ResultSource.MANUAL, null, NOW.plusSeconds(500)), NOW.plusSeconds(500));

        adapter.save(played);

        TournamentMatch stored = adapter.findById(tournament.id()).orElseThrow().bracket().find(match.id())
                .orElseThrow();
        assertThat(stored.table()).isNull();
        assertThat(stored.outcome().playedAt()).isNull();
        assertThat(tableColumns(match)).containsEntry("played_venue_id", null).containsEntry("played_table_id", null);
    }

    @Test
    void aByeIsNotPlayedAtATable() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3), 100);

        adapter.save(tournament);

        assertThat(jdbc.queryForObject("select count(*) from tournament.tournament_match "
                + "where result_source = 'BYE'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from tournament.tournament_match "
                + "where result_source = 'BYE' and (played_venue_id is not null or table_venue_id is not null)",
                Integer.class)).isZero();
        assertThat(adapter.findById(tournament.id()).orElseThrow().bracket().matches().stream()
                .filter(match -> match.outcome() != null)
                .allMatch(match -> match.outcome().playedAt() == null && match.table() == null)).isTrue();
    }

    @Test
    void theDatabaseRefusesATableWithoutItsVenueAndAVenueWithoutItsTable() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        adapter.save(tournament);
        UUID match = ready(tournament).get(0).id().value();

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match set table_venue_id = ? "
                + "where id = ?", VENUE.value(), match)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match set table_id = ? where id = ?",
                TABLE.value(), match)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAPlayedTableWithoutItsVenueAndAPlayedVenueWithoutItsTable() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        TournamentMatch match = ready(tournament).get(0);
        adapter.save(tournament.recordResult(match.id(),
                new Outcome(Side.RED, 2, 0, ResultSource.MANUAL, null, NOW.plusSeconds(500)), NOW.plusSeconds(500)));

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match set played_venue_id = ? "
                + "where id = ?", VENUE.value(), match.id().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match set played_table_id = ? "
                + "where id = ?", TABLE.value(), match.id().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAByePlayedAtATable() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3), 100);
        adapter.save(tournament);

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match "
                + "set played_venue_id = ?, played_table_id = ? where result_source = 'BYE'", VENUE.value(),
                TABLE.value())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAPlaceWherePlayedForAMatchWithoutAResult() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        adapter.save(tournament);

        assertThatThrownBy(() -> jdbc.update("update tournament.tournament_match "
                + "set played_venue_id = ?, played_table_id = ? where id = ?", VENUE.value(), TABLE.value(),
                ready(tournament).get(0).id().value())).isInstanceOf(DataIntegrityViolationException.class);
    }
}
