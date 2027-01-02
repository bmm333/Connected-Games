package com.connectedgames.tournament.adapters.out.persistence;

import java.time.Instant;
import java.util.UUID;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "rejected_result")
class RejectedResultEntity {

    @Id
    private UUID matchId;
    private UUID tournamentId;
    private UUID tournamentMatchId;
    @Enumerated(EnumType.STRING)
    private RejectionReason reason;
    private UUID venueId;
    private UUID tableId;
    private UUID gameTypeId;
    @Enumerated(EnumType.STRING)
    private Side winnerSide;
    private String redParticipantId;
    private String blueParticipantId;
    private int redScore;
    private int blueScore;
    private Instant endedAt;
    private Instant receivedAt;

    protected RejectedResultEntity() {
    }

    RejectionReason reason() {
        return reason;
    }

    RejectedResult toDomain() {
        return new RejectedResult(new MatchId(matchId), new TournamentMatchId(tournamentMatchId), reason,
                venueId == null ? null : new VenueId(venueId), tableId == null ? null : new TableId(tableId),
                gameTypeId == null ? null : new GameTypeId(gameTypeId), winnerSide,
                redParticipantId == null ? null : new ParticipantId(redParticipantId),
                blueParticipantId == null ? null : new ParticipantId(blueParticipantId), redScore, blueScore,
                endedAt, receivedAt);
    }
}
