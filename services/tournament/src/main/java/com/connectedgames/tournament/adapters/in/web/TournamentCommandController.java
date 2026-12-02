package com.connectedgames.tournament.adapters.in.web;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.tournament.adapters.in.web.TournamentRequests.ManualResultRequest;
import com.connectedgames.tournament.adapters.in.web.WebResponses.MatchResponse;
import com.connectedgames.tournament.adapters.in.web.WebResponses.RegistrationResponse;
import com.connectedgames.tournament.adapters.in.web.WebResponses.TournamentResponse;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/tournaments")
class TournamentCommandController {

    private final ManageTournamentUseCase tournaments;
    private final ManageRegistrationsUseCase registrations;
    private final RecordResultUseCase results;
    private final JsonMapper json;

    TournamentCommandController(ManageTournamentUseCase tournaments, ManageRegistrationsUseCase registrations,
                                RecordResultUseCase results, JsonMapper json) {
        this.tournaments = tournaments;
        this.registrations = registrations;
        this.results = results;
        this.json = json;
    }

    @PatchMapping("/{tournamentId}")
    TournamentResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                              @RequestBody JsonNode body) {
        return TournamentResponse.from(tournaments.update(CallerResolver.of(token), new TournamentId(tournamentId),
                TournamentRequests.changes(json, body)));
    }

    @DeleteMapping("/{tournamentId}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId) {
        tournaments.delete(CallerResolver.of(token), new TournamentId(tournamentId));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{tournamentId}/publish")
    TournamentResponse publish(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId) {
        return TournamentResponse.from(tournaments.publish(CallerResolver.of(token), new TournamentId(tournamentId)));
    }

    @PostMapping("/{tournamentId}/start")
    TournamentResponse start(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId) {
        return TournamentResponse.from(tournaments.start(CallerResolver.of(token), new TournamentId(tournamentId)));
    }

    @PostMapping("/{tournamentId}/cancel")
    TournamentResponse cancel(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId) {
        return TournamentResponse.from(tournaments.cancel(CallerResolver.of(token), new TournamentId(tournamentId)));
    }

    @PatchMapping("/{tournamentId}/registrations/{registrationId}")
    RegistrationResponse seed(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                              @PathVariable UUID registrationId, @RequestBody JsonNode body) {
        TournamentId id = new TournamentId(tournamentId);
        return RegistrationResponse.from(id, registrations.seed(CallerResolver.of(token), id,
                new RegistrationId(registrationId), TournamentRequests.seed(body)));
    }

    @DeleteMapping("/{tournamentId}/registrations/{registrationId}")
    ResponseEntity<Void> withdraw(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                                  @PathVariable UUID registrationId) {
        registrations.withdraw(CallerResolver.of(token), new TournamentId(tournamentId),
                new RegistrationId(registrationId));
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{tournamentId}/matches/{tournamentMatchId}/result")
    MatchResponse result(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                         @PathVariable UUID tournamentMatchId, @RequestBody ManualResultRequest body) {
        TournamentId id = new TournamentId(tournamentId);
        return MatchResponse.from(id, results.record(CallerResolver.of(token), id,
                new TournamentMatchId(tournamentMatchId), body.toDomain()));
    }
}
