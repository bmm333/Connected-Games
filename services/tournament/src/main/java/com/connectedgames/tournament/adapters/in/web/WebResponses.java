package com.connectedgames.tournament.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.Advance;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Standing;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.FormatSpec;
import com.connectedgames.tournament.domain.tournament.ParticipantKind;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentSetup;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

final class WebResponses {

    private WebResponses() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record FormatResponse(String type, Seeding seeding, Boolean thirdPlaceMatch, Integer legs) {
        static FormatResponse from(FormatSpec format) {
            return switch (format) {
                case SingleEliminationSpec spec ->
                        new FormatResponse("SINGLE_ELIMINATION", spec.seeding(), spec.thirdPlaceMatch(), null);
                case RoundRobinSpec spec -> new FormatResponse("ROUND_ROBIN", null, null, spec.legs());
            };
        }
    }

    record ScoringResponse(BigDecimal win, BigDecimal draw, BigDecimal loss, List<Tiebreaker> tiebreakers) {
        static ScoringResponse from(ScoringPolicy scoring) {
            return new ScoringResponse(scoring.win(), scoring.draw(), scoring.loss(), scoring.tiebreakers());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record TournamentResponse(UUID id, UUID organizationId, List<UUID> venueIds, UUID gameTypeId, String name,
                              String description, TournamentStatus status, FormatResponse format,
                              ScoringResponse scoring, ParticipantKind participantKind, int squadSize,
                              int minParticipants, Integer maxParticipants, int registeredCount,
                              Integer currentRound, Instant startsAt, Instant registrationClosesAt,
                              Instant createdAt, Instant startedAt, Instant completedAt) {
        static TournamentResponse from(Tournament tournament) {
            TournamentDetails details = tournament.details();
            TournamentSetup setup = tournament.setup();
            OptionalInt round = tournament.currentRound();
            return new TournamentResponse(tournament.id().value(), tournament.organizationId().value(),
                    details.venueIds().stream().map(VenueId::value).sorted().toList(), setup.gameTypeId().value(),
                    details.name(), details.description(), tournament.status(), FormatResponse.from(setup.format()),
                    ScoringResponse.from(setup.scoring()), setup.participantKind(), setup.squadSize(),
                    details.minParticipants(), details.maxParticipants(), tournament.registeredCount(),
                    round.isPresent() ? round.getAsInt() : null, details.startsAt(), details.registrationClosesAt(),
                    tournament.createdAt(), tournament.startedAt(), tournament.completedAt());
        }
    }

    record MemberResponse(UUID playerId, String displayName) {
        static MemberResponse from(Member member) {
            return new MemberResponse(member.playerId().value(), member.displayName());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record RegistrationResponse(UUID id, UUID tournamentId, String participantId, String displayName,
                                List<MemberResponse> members, Integer seed, Instant registeredAt) {
        static RegistrationResponse from(TournamentId tournamentId, Registration registration) {
            return new RegistrationResponse(registration.id().value(), tournamentId.value(),
                    registration.participantId().value(), registration.displayName(),
                    registration.members().stream().map(MemberResponse::from).toList(), registration.seed(),
                    registration.registeredAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record MatchSideResponse(Side side, String participantId, String displayName) {
        static MatchSideResponse from(Side side, Entrant entrant) {
            return entrant == null
                    ? new MatchSideResponse(side, null, null)
                    : new MatchSideResponse(side, entrant.id().value(), entrant.displayName());
        }
    }

    record AdvanceResponse(UUID tournamentMatchId, Side side) {
        static AdvanceResponse from(Advance advance) {
            return advance == null ? null : new AdvanceResponse(advance.matchId().value(), advance.side());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ResultResponse(ResultSource source, Side winnerSide, int redScore, int blueScore, UUID matchId,
                          UUID venueId, UUID tableId, Instant completedAt) {
        static ResultResponse from(Outcome outcome) {
            if (outcome == null) {
                return null;
            }
            MatchTable playedAt = outcome.playedAt();
            return new ResultResponse(outcome.source(), outcome.winnerSide(), outcome.redScore(),
                    outcome.blueScore(), outcome.matchId() == null ? null : outcome.matchId().value(),
                    playedAt == null ? null : playedAt.venueId().value(),
                    playedAt == null ? null : playedAt.tableId().value(), outcome.completedAt());
        }
    }

    record TableResponse(UUID venueId, UUID tableId) {
        static TableResponse from(MatchTable table) {
            return table == null ? null : new TableResponse(table.venueId().value(), table.tableId().value());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record MatchResponse(UUID id, UUID tournamentId, int round, int slot, boolean thirdPlace,
                         TournamentMatchStatus status, List<MatchSideResponse> sides, AdvanceResponse advancesTo,
                         TableResponse table, ResultResponse result) {
        static MatchResponse from(TournamentId tournamentId, TournamentMatch match) {
            return new MatchResponse(match.id().value(), tournamentId.value(), match.round(), match.slot(),
                    match.thirdPlace(), match.status(),
                    List.of(MatchSideResponse.from(Side.RED, match.red()),
                            MatchSideResponse.from(Side.BLUE, match.blue())),
                    AdvanceResponse.from(match.winnerGoesTo()), TableResponse.from(match.table()),
                    ResultResponse.from(match.outcome()));
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record RejectedResultResponse(UUID matchId, UUID tournamentMatchId, RejectionReason reason, UUID venueId,
                                  UUID tableId, UUID gameTypeId, Side winnerSide, String redParticipantId,
                                  String blueParticipantId, int redScore, int blueScore, Instant endedAt,
                                  Instant receivedAt) {
        static RejectedResultResponse from(RejectedResult result) {
            return new RejectedResultResponse(result.matchId().value(), result.tournamentMatchId().value(),
                    result.reason(), result.venueId() == null ? null : result.venueId().value(),
                    result.tableId() == null ? null : result.tableId().value(),
                    result.gameTypeId() == null ? null : result.gameTypeId().value(), result.winnerSide(),
                    result.red() == null ? null : result.red().value(),
                    result.blue() == null ? null : result.blue().value(), result.redScore(), result.blueScore(),
                    result.endedAt(), result.receivedAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record StandingResponse(int rank, String participantId, String displayName, int played, int wins, int draws,
                            int losses, BigDecimal points, int scoreFor, int scoreAgainst,
                            Integer eliminatedInRound) {
        static StandingResponse from(Standing standing) {
            return new StandingResponse(standing.rank(), standing.entrant().id().value(),
                    standing.entrant().displayName(), standing.played(), standing.wins(), standing.draws(),
                    standing.losses(), standing.points(), standing.scoreFor(), standing.scoreAgainst(),
                    standing.eliminatedInRound());
        }
    }
}
