package com.connectedgames.tournament.application;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

final class Access {

    private Access() {
    }

    static Tournament load(TournamentRepository tournaments, Caller caller, TournamentId id) {
        return visibleTo(caller, tournaments.findById(id).orElseThrow(TournamentNotFoundException::new));
    }

    static Tournament loadForUpdate(TournamentRepository tournaments, Caller caller, TournamentId id) {
        return visibleTo(caller, tournaments.findByIdForUpdate(id).orElseThrow(TournamentNotFoundException::new));
    }

    static Tournament loadAsManager(TournamentRepository tournaments, Caller caller, TournamentId id) {
        Tournament tournament = loadForUpdate(tournaments, caller, id);
        requireManager(caller, tournament);
        return tournament;
    }

    static void requireManager(Caller caller, Tournament tournament) {
        if (!caller.manages(tournament.organizationId())) {
            throw new ForbiddenException("Only a manager of the organization can do this");
        }
    }

    private static Tournament visibleTo(Caller caller, Tournament tournament) {
        if (tournament.status() == TournamentStatus.DRAFT && !caller.manages(tournament.organizationId())) {
            throw new TournamentNotFoundException();
        }
        return tournament;
    }
}
