package com.connectedgames.tournament.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.out.RejectedResults;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;

final class InMemoryRejectedResults implements RejectedResults {

    private final Map<MatchId, TournamentId> tournaments = new LinkedHashMap<>();
    private final Map<MatchId, RejectedResult> results = new LinkedHashMap<>();

    @Override
    public void add(TournamentId tournament, RejectedResult result) {
        if (results.putIfAbsent(result.matchId(), result) == null) {
            tournaments.put(result.matchId(), tournament);
        }
    }

    @Override
    public Optional<RejectionReason> reasonOf(MatchId match) {
        return Optional.ofNullable(results.get(match)).map(RejectedResult::reason);
    }

    @Override
    public List<RejectedResult> of(TournamentId tournament, Page page) {
        List<RejectedResult> found = new ArrayList<>(results.values().stream()
                .filter(result -> tournament.equals(tournaments.get(result.matchId())))
                .sorted(Comparator.comparing(RejectedResult::receivedAt).reversed()
                        .thenComparing(result -> result.matchId().value()))
                .toList());
        return page.slice(found);
    }

    int size() {
        return results.size();
    }
}
