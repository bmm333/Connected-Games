package com.connectedgames.tournament.adapters.out.persistence;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.participant;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.tournament.Tournament;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, RejectedResultsPersistenceAdapter.class,
        TournamentPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RejectedResultsPersistenceAdapterTest {

    private static final Page ALL = new Page(100, 0);

    @Autowired
    private RejectedResultsPersistenceAdapter rejected;
    @Autowired
    private TournamentPersistenceAdapter tournaments;
    @Autowired
    private JdbcTemplate jdbc;

    private Tournament tournament;
    private TournamentMatchId match;

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
        tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        tournaments.save(tournament);
        match = tournament.bracket().matches().get(0).id();
    }

    private int count() {
        return jdbc.queryForObject("select count(*) from tournament.rejected_result", Integer.class);
    }

    private RejectedResult result(int index, RejectionReason reason, Instant receivedAt) {
        return new RejectedResult(new MatchId(new UUID(31, index)), match, reason, VENUE, TABLE,
                new GameTypeId(new UUID(11, 2)), Side.RED, participant(1), participant(2), 5, 3,
                NOW.plusSeconds(100), receivedAt);
    }

    private RejectedResult result(int index, Instant receivedAt) {
        return result(index, RejectionReason.OTHER_TABLE, receivedAt);
    }

    @Test
    void anAddedResultComesBackWithEveryField() {
        RejectedResult full = result(1, NOW.plusSeconds(200));

        rejected.add(tournament.id(), full);

        assertThat(rejected.of(tournament.id(), ALL)).containsExactly(full);
    }

    @Test
    void aResultWithoutWhatTheHubDidNotSendComesBack() {
        RejectedResult bare = new RejectedResult(new MatchId(new UUID(31, 1)), match,
                RejectionReason.NOT_ON_A_TABLE, null, null, null, null, null, null, 0, 0, NOW.plusSeconds(100),
                NOW.plusSeconds(200));

        rejected.add(tournament.id(), bare);

        assertThat(rejected.of(tournament.id(), ALL)).containsExactly(bare);
    }

    @Test
    void everyReasonIsStored() {
        RejectionReason[] reasons = RejectionReason.values();
        for (int index = 0; index < reasons.length; index++) {
            rejected.add(tournament.id(), result(index + 1, reasons[index], NOW.plusSeconds(200 - index)));
        }

        assertThat(rejected.of(tournament.id(), ALL)).extracting(RejectedResult::reason)
                .containsExactly(reasons);
    }

    @Test
    void theSameMatchTwiceIsKeptOnce() {
        RejectedResult first = result(1, RejectionReason.OTHER_TABLE, NOW.plusSeconds(200));
        RejectedResult again = result(1, RejectionReason.ALREADY_PLAYED, NOW.plusSeconds(300));

        rejected.add(tournament.id(), first);
        rejected.add(tournament.id(), again);

        assertThat(rejected.of(tournament.id(), ALL)).containsExactly(first);
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void theReasonOfARejectedMatchIsFoundByItsMatch() {
        RejectedResult first = result(1, RejectionReason.OTHER_TABLE, NOW.plusSeconds(200));
        rejected.add(tournament.id(), first);

        assertThat(rejected.reasonOf(first.matchId())).contains(RejectionReason.OTHER_TABLE);
        assertThat(rejected.reasonOf(new MatchId(new UUID(99, 99)))).isEmpty();
    }

    @Test
    void theMostRecentComesFirstAndTheMatchDecidesBetweenResultsOfTheSameInstant() {
        RejectedResult oldest = result(1, NOW.plusSeconds(100));
        RejectedResult sameInstantLater = result(4, NOW.plusSeconds(200));
        RejectedResult sameInstantEarlier = result(2, NOW.plusSeconds(200));
        RejectedResult newest = result(3, NOW.plusSeconds(300));

        rejected.add(tournament.id(), oldest);
        rejected.add(tournament.id(), sameInstantLater);
        rejected.add(tournament.id(), newest);
        rejected.add(tournament.id(), sameInstantEarlier);

        assertThat(rejected.of(tournament.id(), ALL))
                .containsExactly(newest, sameInstantEarlier, sameInstantLater, oldest);
    }

    @Test
    void theResultsArePaged() {
        for (int index = 1; index <= 5; index++) {
            rejected.add(tournament.id(), result(index, NOW.plusSeconds(index)));
        }

        assertThat(rejected.of(tournament.id(), new Page(2, 0))).extracting(RejectedResult::matchId)
                .containsExactly(new MatchId(new UUID(31, 5)), new MatchId(new UUID(31, 4)));
        assertThat(rejected.of(tournament.id(), new Page(2, 2))).extracting(RejectedResult::matchId)
                .containsExactly(new MatchId(new UUID(31, 3)), new MatchId(new UUID(31, 2)));
        assertThat(rejected.of(tournament.id(), new Page(2, 4))).extracting(RejectedResult::matchId)
                .containsExactly(new MatchId(new UUID(31, 1)));
        assertThat(rejected.of(tournament.id(), new Page(2, 6))).isEmpty();
    }

    @Test
    void aTournamentSeesOnlyItsOwnResults() {
        Tournament other = started(withPlayers(open(2, ORG_A, CHESS), 3, 4), 200);
        tournaments.save(other);
        RejectedResult mine = result(1, NOW.plusSeconds(100));
        RejectedResult theirs = new RejectedResult(new MatchId(new UUID(31, 2)),
                other.bracket().matches().get(0).id(), RejectionReason.OTHER_GAME, VENUE, TABLE, null, Side.BLUE,
                participant(3), participant(4), 1, 2, NOW.plusSeconds(100), NOW.plusSeconds(150));

        rejected.add(tournament.id(), mine);
        rejected.add(other.id(), theirs);

        assertThat(rejected.of(tournament.id(), ALL)).containsExactly(mine);
        assertThat(rejected.of(other.id(), ALL)).containsExactly(theirs);
    }

    @Test
    void aTournamentWithoutRejectedResultsHasNone() {
        assertThat(rejected.of(tournament.id(), ALL)).isEmpty();
    }

    @Test
    void deletingTheTournamentDeletesItsRejectedResults() {
        rejected.add(tournament.id(), result(1, NOW.plusSeconds(100)));
        rejected.add(tournament.id(), result(2, NOW.plusSeconds(200)));

        tournaments.delete(tournament.id());

        assertThat(count()).isZero();
    }

    @Test
    void theDatabaseRefusesAReasonItDoesNotKnow() {
        assertThatThrownBy(() -> jdbc.update("insert into tournament.rejected_result (match_id, tournament_id, "
                + "tournament_match_id, reason, red_score, blue_score, ended_at, received_at) "
                + "values (?, ?, ?, 'LATE', 1, 0, now(), now())", new UUID(31, 9), tournament.id().value(),
                match.value())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesANegativeScore() {
        assertThatThrownBy(() -> jdbc.update("insert into tournament.rejected_result (match_id, tournament_id, "
                + "tournament_match_id, reason, red_score, blue_score, ended_at, received_at) "
                + "values (?, ?, ?, 'OTHER_TABLE', -1, 0, now(), now())", new UUID(31, 9), tournament.id().value(),
                match.value())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesAResultOfATournamentThatDoesNotExist() {
        assertThatThrownBy(() -> jdbc.update("insert into tournament.rejected_result (match_id, tournament_id, "
                + "tournament_match_id, reason, red_score, blue_score, ended_at, received_at) "
                + "values (?, ?, ?, 'OTHER_TABLE', 1, 0, now(), now())", new UUID(31, 9), new UUID(20, 99),
                match.value())).isInstanceOf(DataIntegrityViolationException.class);
    }
}
