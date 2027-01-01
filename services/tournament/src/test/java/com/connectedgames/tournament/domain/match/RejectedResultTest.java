package com.connectedgames.tournament.domain.match;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class RejectedResultTest {

    private static final Instant ENDED = Instant.parse("2026-11-27T10:00:00Z");
    private static final Instant RECEIVED = ENDED.plusSeconds(2);
    private static final MatchId MATCH = new MatchId(new UUID(30, 1));
    private static final TournamentMatchId TOURNAMENT_MATCH = new TournamentMatchId(new UUID(22, 1));
    private static final VenueId VENUE = new VenueId(new UUID(5, 1));
    private static final TableId TABLE = new TableId(new UUID(6, 1));
    private static final GameTypeId GAME = new GameTypeId(new UUID(7, 1));
    private static final ParticipantId ADA = new ParticipantId("ada");
    private static final ParticipantId BRUNO = new ParticipantId("bruno");

    private static RejectedResult rejected(RejectionReason reason, int redScore, int blueScore) {
        return new RejectedResult(MATCH, TOURNAMENT_MATCH, reason, VENUE, TABLE, GAME, Side.RED, ADA, BRUNO,
                redScore, blueScore, ENDED, RECEIVED);
    }

    @Test
    void keepsWhatTheMatchServiceSentAndWhy() {
        RejectedResult result = rejected(RejectionReason.OTHER_TABLE, 5, 2);

        assertThat(result.matchId()).isEqualTo(MATCH);
        assertThat(result.tournamentMatchId()).isEqualTo(TOURNAMENT_MATCH);
        assertThat(result.reason()).isEqualTo(RejectionReason.OTHER_TABLE);
        assertThat(result.venueId()).isEqualTo(VENUE);
        assertThat(result.tableId()).isEqualTo(TABLE);
        assertThat(result.gameTypeId()).isEqualTo(GAME);
        assertThat(result.winnerSide()).isEqualTo(Side.RED);
        assertThat(result.red()).isEqualTo(ADA);
        assertThat(result.blue()).isEqualTo(BRUNO);
        assertThat(result.redScore()).isEqualTo(5);
        assertThat(result.blueScore()).isEqualTo(2);
        assertThat(result.endedAt()).isEqualTo(ENDED);
        assertThat(result.receivedAt()).isEqualTo(RECEIVED);
    }

    @Test
    void theTableTheGameTheWinnerAndTheParticipantsMayBeMissing() {
        RejectedResult result = new RejectedResult(MATCH, TOURNAMENT_MATCH, RejectionReason.OTHER_TABLE, null, null,
                null, null, null, null, 0, 0, ENDED, RECEIVED);

        assertThat(result.venueId()).isNull();
        assertThat(result.tableId()).isNull();
        assertThat(result.gameTypeId()).isNull();
        assertThat(result.winnerSide()).isNull();
        assertThat(result.red()).isNull();
        assertThat(result.blue()).isNull();
    }

    @Test
    void needsTheMatchTheTournamentMatchTheReasonAndTheTimes() {
        assertThatNullPointerException().isThrownBy(() -> new RejectedResult(null, TOURNAMENT_MATCH,
                RejectionReason.OTHER_TABLE, VENUE, TABLE, GAME, Side.RED, ADA, BRUNO, 5, 2, ENDED, RECEIVED));
        assertThatNullPointerException().isThrownBy(() -> new RejectedResult(MATCH, null,
                RejectionReason.OTHER_TABLE, VENUE, TABLE, GAME, Side.RED, ADA, BRUNO, 5, 2, ENDED, RECEIVED));
        assertThatNullPointerException().isThrownBy(() -> new RejectedResult(MATCH, TOURNAMENT_MATCH, null, VENUE,
                TABLE, GAME, Side.RED, ADA, BRUNO, 5, 2, ENDED, RECEIVED));
        assertThatNullPointerException().isThrownBy(() -> new RejectedResult(MATCH, TOURNAMENT_MATCH,
                RejectionReason.OTHER_TABLE, VENUE, TABLE, GAME, Side.RED, ADA, BRUNO, 5, 2, null, RECEIVED));
        assertThatNullPointerException().isThrownBy(() -> new RejectedResult(MATCH, TOURNAMENT_MATCH,
                RejectionReason.OTHER_TABLE, VENUE, TABLE, GAME, Side.RED, ADA, BRUNO, 5, 2, ENDED, null));
    }

    @Test
    void aScoreCannotBeNegative() {
        assertThatIllegalArgumentException().isThrownBy(() -> rejected(RejectionReason.OTHER_GAME, -1, 2))
                .withMessage("A score cannot be negative");
        assertThatIllegalArgumentException().isThrownBy(() -> rejected(RejectionReason.OTHER_GAME, 5, -1))
                .withMessage("A score cannot be negative");
    }

    @Test
    void aDrawWithoutGoalsCanBeRejectedToo() {
        RejectedResult result = new RejectedResult(MATCH, TOURNAMENT_MATCH, RejectionReason.ALREADY_PLAYED, VENUE,
                TABLE, GAME, null, ADA, BRUNO, 0, 0, ENDED, RECEIVED);

        assertThat(result.winnerSide()).isNull();
        assertThat(result.redScore()).isZero();
    }

    @Test
    void theReasonsAreTheOnesOfTheContract() {
        assertThat(RejectionReason.values()).containsExactly(RejectionReason.NOT_ON_A_TABLE,
                RejectionReason.OTHER_TABLE, RejectionReason.OTHER_GAME, RejectionReason.OTHER_PARTICIPANTS,
                RejectionReason.ALREADY_PLAYED, RejectionReason.OTHER_TENANT);
        assertThat(Arrays.stream(RejectionReason.values()).map(reason -> rejected(reason, 1, 0).reason()))
                .containsExactly(RejectionReason.values());
    }
}
