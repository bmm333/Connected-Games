package com.connectedgames.tournament.domain.match;

import java.time.Instant;
import java.util.Objects;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;

public record RejectedResult(MatchId matchId, TournamentMatchId tournamentMatchId, RejectionReason reason,
                             VenueId venueId, TableId tableId, GameTypeId gameTypeId, Side winnerSide,
                             ParticipantId red, ParticipantId blue, int redScore, int blueScore, Instant endedAt,
                             Instant receivedAt) {

    public RejectedResult {
        Objects.requireNonNull(matchId, "matchId");
        Objects.requireNonNull(tournamentMatchId, "tournamentMatchId");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(endedAt, "endedAt");
        Objects.requireNonNull(receivedAt, "receivedAt");
        if (redScore < 0 || blueScore < 0) {
            throw new IllegalArgumentException("A score cannot be negative");
        }
    }
}
