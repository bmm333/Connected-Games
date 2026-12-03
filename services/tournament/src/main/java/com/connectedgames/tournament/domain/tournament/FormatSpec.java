package com.connectedgames.tournament.domain.tournament;

import com.connectedgames.tournament.domain.format.TournamentFormat;

public sealed interface FormatSpec permits SingleEliminationSpec, RoundRobinSpec {

    Seeding seeding();

    TournamentFormat format();

    int maxParticipants();
}
