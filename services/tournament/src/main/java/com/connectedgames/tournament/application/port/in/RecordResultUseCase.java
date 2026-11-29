package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.TournamentMatch;

public interface RecordResultUseCase {

    TournamentMatch record(Caller caller, TournamentId id, TournamentMatchId matchId, ManualResult result);
}
