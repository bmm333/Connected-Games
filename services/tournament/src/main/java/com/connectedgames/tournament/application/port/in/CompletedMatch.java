package com.connectedgames.tournament.application.port.in;

import java.time.Instant;
import java.util.Objects;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;

public record CompletedMatch(OrganizationId tenantId, VenueId venueId, TableId tableId, GameTypeId gameTypeId,
                             MatchId matchId, TournamentMatchId tournamentMatchId, boolean cancelled,
                             Side winnerSide, ParticipantId red, ParticipantId blue, int redScore, int blueScore,
                             Instant endedAt) {

    public CompletedMatch {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(matchId, "matchId");
        Objects.requireNonNull(endedAt, "endedAt");
    }
}
