package com.connectedgames.tournament.adapters.in.web;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.connectedgames.tournament.adapters.in.web.TournamentRequests.TableRequest;
import com.connectedgames.tournament.adapters.in.web.WebResponses.MatchResponse;
import com.connectedgames.tournament.application.port.in.ChooseTablesUseCase;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;

@RestController
@RequestMapping("/tournaments/{tournamentId}/matches/{tournamentMatchId}/table")
class TournamentTableController {

    private final ChooseTablesUseCase tables;

    TournamentTableController(ChooseTablesUseCase tables) {
        this.tables = tables;
    }

    @PutMapping
    MatchResponse putOnTable(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                             @PathVariable UUID tournamentMatchId, @RequestBody TableRequest body) {
        TournamentId id = new TournamentId(tournamentId);
        return MatchResponse.from(id, tables.putOnTable(CallerResolver.of(token), id,
                new TournamentMatchId(tournamentMatchId), body.toDomain()));
    }

    @DeleteMapping
    MatchResponse freeTable(@AuthenticationPrincipal Jwt token, @PathVariable UUID tournamentId,
                            @PathVariable UUID tournamentMatchId) {
        TournamentId id = new TournamentId(tournamentId);
        return MatchResponse.from(id, tables.freeTable(CallerResolver.of(token), id,
                new TournamentMatchId(tournamentMatchId)));
    }
}
