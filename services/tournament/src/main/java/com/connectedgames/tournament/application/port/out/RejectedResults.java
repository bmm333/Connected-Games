package com.connectedgames.tournament.application.port.out;

import java.util.List;
import java.util.Optional;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;

public interface RejectedResults {

    void add(TournamentId tournament, RejectedResult result);

    Optional<RejectionReason> reasonOf(MatchId match);

    List<RejectedResult> of(TournamentId tournament, Page page);
}
