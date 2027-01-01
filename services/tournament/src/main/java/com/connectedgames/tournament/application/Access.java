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

    static Tournament loadAsOrganizer(TournamentRepository tournaments, Caller caller, TournamentId id) {
        Tournament tournament = loadForUpdate(tournaments, caller, id);
        requireOrganizer(caller, tournament);
        return tournament;
    }

    static boolean organizes(Caller caller, Tournament tournament) {
        return caller.managesAll(tournament.organizationId(), tournament.details().venueIds());
    }

    static void requireOrganizer(Caller caller, Tournament tournament) {
        if (!organizes(caller, tournament)) {
            throw new ForbiddenException("Only a manager of every venue of the tournament can do this");
        }
    }

    private static Tournament visibleTo(Caller caller, Tournament tournament) {
        if (tournament.status() == TournamentStatus.DRAFT
                && !caller.managesAny(tournament.organizationId(), tournament.details().venueIds())) {
            throw new TournamentNotFoundException();
        }
        return tournament;
    }
}
