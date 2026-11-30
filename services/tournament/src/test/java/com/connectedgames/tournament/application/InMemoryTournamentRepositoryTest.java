package com.connectedgames.tournament.application;

import com.connectedgames.tournament.application.port.out.TournamentRepository;

class InMemoryTournamentRepositoryTest extends TournamentRepositoryContract {

    @Override
    public TournamentRepository newRepository() {
        return new InMemoryTournamentRepository();
    }
}
