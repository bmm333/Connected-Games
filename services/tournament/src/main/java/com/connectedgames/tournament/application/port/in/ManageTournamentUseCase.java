package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.tournament.Tournament;

public interface ManageTournamentUseCase {

    Tournament create(Caller caller, NewTournament request);

    Created<Tournament> create(Caller caller, NewTournament request, Idempotency idempotency);

    Tournament update(Caller caller, TournamentId id, TournamentChanges changes);

    void delete(Caller caller, TournamentId id);

    Tournament publish(Caller caller, TournamentId id);

    Tournament start(Caller caller, TournamentId id);

    Tournament cancel(Caller caller, TournamentId id);
}
