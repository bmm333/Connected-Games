package com.connectedgames.tournament.application.port.out;

import java.util.List;
import java.util.Optional;

import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.tournament.Tournament;

public interface TournamentRepository {

    Optional<Tournament> findById(TournamentId id);

    Optional<Tournament> findByIdForUpdate(TournamentId id);

    Optional<Tournament> findByTournamentMatchIdForUpdate(TournamentMatchId id);

    List<Tournament> search(TournamentSearch search);

    void save(Tournament tournament);

    void delete(TournamentId id);
}
