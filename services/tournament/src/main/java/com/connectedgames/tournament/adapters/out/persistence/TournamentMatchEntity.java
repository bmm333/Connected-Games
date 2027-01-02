package com.connectedgames.tournament.adapters.out.persistence;

import java.time.Instant;
import java.util.UUID;

import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.Advance;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "tournament_match")
class TournamentMatchEntity {

    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tournament_id")
    private TournamentEntity tournament;
    private int position;
    private int round;
    private int slot;
    private boolean thirdPlace;
    private String redParticipantId;
    private String redDisplayName;
    private String blueParticipantId;
    private String blueDisplayName;
    private UUID winnerGoesToMatchId;
    @Enumerated(EnumType.STRING)
    private Side winnerGoesToSide;
    private UUID loserGoesToMatchId;
    @Enumerated(EnumType.STRING)
    private Side loserGoesToSide;
    @Enumerated(EnumType.STRING)
    private Side winnerSide;
    private Integer redScore;
    private Integer blueScore;
    @Enumerated(EnumType.STRING)
    private ResultSource resultSource;
    private UUID resultMatchId;
    private Instant completedAt;
    private UUID tableVenueId;
    private UUID tableId;
    private UUID playedVenueId;
    private UUID playedTableId;

    protected TournamentMatchEntity() {
    }

    static TournamentMatchEntity create(TournamentEntity tournament, UUID id) {
        TournamentMatchEntity row = new TournamentMatchEntity();
        row.tournament = tournament;
        row.id = id;
        return row;
    }

    UUID id() {
        return id;
    }

    void update(int position, TournamentMatch match) {
        this.position = position;
        round = match.round();
        slot = match.slot();
        thirdPlace = match.thirdPlace();
        redParticipantId = match.red() == null ? null : match.red().id().value();
        redDisplayName = match.red() == null ? null : match.red().displayName();
        blueParticipantId = match.blue() == null ? null : match.blue().id().value();
        blueDisplayName = match.blue() == null ? null : match.blue().displayName();
        winnerGoesToMatchId = match.winnerGoesTo() == null ? null : match.winnerGoesTo().matchId().value();
        winnerGoesToSide = match.winnerGoesTo() == null ? null : match.winnerGoesTo().side();
        loserGoesToMatchId = match.loserGoesTo() == null ? null : match.loserGoesTo().matchId().value();
        loserGoesToSide = match.loserGoesTo() == null ? null : match.loserGoesTo().side();
        Outcome outcome = match.outcome();
        winnerSide = outcome == null ? null : outcome.winnerSide();
        redScore = outcome == null ? null : outcome.redScore();
        blueScore = outcome == null ? null : outcome.blueScore();
        resultSource = outcome == null ? null : outcome.source();
        resultMatchId = outcome == null || outcome.matchId() == null ? null : outcome.matchId().value();
        completedAt = outcome == null ? null : outcome.completedAt();
        MatchTable table = match.table();
        tableVenueId = table == null ? null : table.venueId().value();
        tableId = table == null ? null : table.tableId().value();
        MatchTable playedAt = outcome == null ? null : outcome.playedAt();
        playedVenueId = playedAt == null ? null : playedAt.venueId().value();
        playedTableId = playedAt == null ? null : playedAt.tableId().value();
    }

    TournamentMatch toDomain() {
        Entrant red = redParticipantId == null ? null
                : new Entrant(new ParticipantId(redParticipantId), redDisplayName);
        Entrant blue = blueParticipantId == null ? null
                : new Entrant(new ParticipantId(blueParticipantId), blueDisplayName);
        Advance winnerGoesTo = winnerGoesToMatchId == null ? null
                : new Advance(new TournamentMatchId(winnerGoesToMatchId), winnerGoesToSide);
        Advance loserGoesTo = loserGoesToMatchId == null ? null
                : new Advance(new TournamentMatchId(loserGoesToMatchId), loserGoesToSide);
        Outcome outcome = resultSource == null ? null
                : new Outcome(winnerSide, redScore, blueScore, resultSource,
                        resultMatchId == null ? null : new MatchId(resultMatchId), completedAt,
                        tableOf(playedVenueId, playedTableId));
        return new TournamentMatch(new TournamentMatchId(id), round, slot, thirdPlace, red, blue, winnerGoesTo,
                loserGoesTo, outcome, tableOf(tableVenueId, tableId));
    }

    private static MatchTable tableOf(UUID venue, UUID table) {
        return venue == null ? null : new MatchTable(new VenueId(venue), new TableId(table));
    }
}
