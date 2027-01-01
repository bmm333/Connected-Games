package com.connectedgames.tournament.application.port.in;

import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;

public interface ChooseTablesUseCase {

    TournamentMatch putOnTable(Caller caller, TournamentId id, TournamentMatchId matchId, MatchTable table);

    TournamentMatch freeTable(Caller caller, TournamentId id, TournamentMatchId matchId);
}
