package com.connectedgames.tournament.domain.tournament;

import com.connectedgames.tournament.domain.format.RoundRobin;
import com.connectedgames.tournament.domain.format.TournamentFormat;

public record RoundRobinSpec(int legs) implements FormatSpec {

    public RoundRobinSpec {
        new RoundRobin(legs);
    }

    @Override
    public Seeding seeding() {
        return Seeding.RANDOM;
    }

    @Override
    public TournamentFormat format() {
        return new RoundRobin(legs);
    }

    @Override
    public int maxParticipants() {
        return RoundRobin.MAX_ENTRANTS;
    }
}
