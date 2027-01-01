package com.connectedgames.tournament.adapters.in.web;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.tournament.adapters.in.web.WebResponses.MatchResponse;
import com.connectedgames.tournament.adapters.in.web.WebResponses.RegistrationResponse;
import com.connectedgames.tournament.adapters.in.web.WebResponses.RejectedResultResponse;
import com.connectedgames.tournament.adapters.in.web.WebResponses.StandingResponse;
import com.connectedgames.tournament.adapters.in.web.WebResponses.TournamentResponse;
import com.connectedgames.tournament.application.port.in.MatchFilter;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.in.TournamentFilter;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

@RestController
@RequestMapping("/tournaments")
class TournamentQueryController {

    private final QueryTournamentsUseCase tournaments;

    TournamentQueryController(QueryTournamentsUseCase tournaments) {
        this.tournaments = tournaments;
    }

    @GetMapping
    List<TournamentResponse> list(@AuthenticationPrincipal Jwt token,
                                  @RequestParam(required = false) TournamentStatus status,
                                  @RequestParam(required = false) UUID gameTypeId,
                                  @RequestParam(required = false) UUID venueId,
                                  @RequestParam(required = false) UUID organizationId,
                                  @RequestParam(defaultValue = "false") boolean mine,
                                  @RequestParam(defaultValue = "20") int limit,
                                  @RequestParam(defaultValue = "0") int offset) {
        TournamentFilter filter = new TournamentFilter(status,
                gameTypeId == null ? null : new GameTypeId(gameTypeId),
                venueId == null ? null : new VenueId(venueId),
                organizationId == null ? null : new OrganizationId(organizationId),
                mine, page(limit, offset, 100));
        return tournaments.list(CallerResolver.of(token), filter).stream().map(TournamentResponse::from).toList();
    }

    @GetMapping("/{tournamentId}")
    TournamentResponse get(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId) {
        return TournamentResponse.from(tournaments.get(CallerResolver.of(token), new TournamentId(tournamentId)));
    }

    @GetMapping("/{tournamentId}/registrations")
    List<RegistrationResponse> registrations(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                                             @RequestParam(defaultValue = "20") int limit,
                                             @RequestParam(defaultValue = "0") int offset) {
        TournamentId id = new TournamentId(tournamentId);
        return tournaments.registrations(CallerResolver.of(token), id, page(limit, offset, 100)).stream()
                .map(registration -> RegistrationResponse.from(id, registration))
                .toList();
    }

    @GetMapping("/{tournamentId}/matches")
    List<MatchResponse> matches(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                                @RequestParam(required = false) Integer round,
                                @RequestParam(required = false) TournamentMatchStatus status,
                                @RequestParam(required = false) String participantId,
                                @RequestParam(required = false) UUID venueId,
                                @RequestParam(defaultValue = "100") int limit,
                                @RequestParam(defaultValue = "0") int offset) {
        if (round != null && round < 1) {
            throw new IllegalArgumentException("round starts from 1");
        }
        TournamentId id = new TournamentId(tournamentId);
        MatchFilter filter = new MatchFilter(round, status,
                participantId == null ? null : new ParticipantId(participantId),
                venueId == null ? null : new VenueId(venueId), page(limit, offset, 500));
        return tournaments.matches(CallerResolver.of(token), id, filter).stream()
                .map(match -> MatchResponse.from(id, match))
                .toList();
    }

    @GetMapping("/{tournamentId}/matches/{tournamentMatchId}")
    MatchResponse match(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                        @PathVariable UUID tournamentMatchId) {
        TournamentId id = new TournamentId(tournamentId);
        return MatchResponse.from(id,
                tournaments.match(CallerResolver.of(token), id, new TournamentMatchId(tournamentMatchId)));
    }

    @GetMapping("/{tournamentId}/rejected-results")
    List<RejectedResultResponse> rejectedResults(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                                                 @RequestParam(defaultValue = "20") int limit,
                                                 @RequestParam(defaultValue = "0") int offset) {
        return tournaments.rejectedResults(CallerResolver.of(token), new TournamentId(tournamentId),
                        page(limit, offset, 100)).stream()
                .map(RejectedResultResponse::from)
                .toList();
    }

    @GetMapping("/{tournamentId}/standings")
    List<StandingResponse> standings(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId) {
        return tournaments.standings(CallerResolver.of(token), new TournamentId(tournamentId)).stream()
                .map(StandingResponse::from)
                .toList();
    }

    private static Page page(int limit, int offset, int max) {
        if (limit > max) {
            throw new IllegalArgumentException("limit goes up to " + max);
        }
        return new Page(limit, offset);
    }
}
