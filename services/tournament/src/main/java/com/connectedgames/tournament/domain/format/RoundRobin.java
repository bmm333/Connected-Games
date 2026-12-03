package com.connectedgames.tournament.domain.format;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.bracket.BracketKind;
import com.connectedgames.tournament.domain.match.Entrant;
import com.connectedgames.tournament.domain.match.TournamentMatch;

public record RoundRobin(int legs) implements TournamentFormat {

    public static final int MAX_ENTRANTS = 32;
    public static final int MAX_LEGS = 2;

    public RoundRobin {
        if (legs < 1 || legs > MAX_LEGS) {
            throw new IllegalArgumentException("A round robin has 1 or " + MAX_LEGS + " legs");
        }
    }

    @Override
    public BracketKind kind() {
        return BracketKind.ROUND_ROBIN;
    }

    @Override
    public List<TournamentMatch> createMatches(List<Entrant> inSeedOrder, Instant now,
                                               Supplier<TournamentMatchId> ids) {
        Objects.requireNonNull(inSeedOrder, "inSeedOrder");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(ids, "ids");
        int count = inSeedOrder.size();
        if (count < 2) {
            throw new IllegalArgumentException("A round robin needs at least 2 entrants");
        }
        if (count > MAX_ENTRANTS) {
            throw new IllegalArgumentException("A round robin has at most " + MAX_ENTRANTS + " entrants");
        }
        if (new HashSet<>(inSeedOrder.stream().map(Entrant::id).toList()).size() != count) {
            throw new IllegalArgumentException("A participant is in the round robin twice");
        }

        List<Entrant> ring = new ArrayList<>(inSeedOrder);
        if (count % 2 == 1) {
            ring.add(null);
        }
        int size = ring.size();
        int roundsPerLeg = size - 1;
        List<TournamentMatch> matches = new ArrayList<>();
        for (int leg = 0; leg < legs; leg++) {
            List<Entrant> turn = new ArrayList<>(ring);
            for (int r = 0; r < roundsPerLeg; r++) {
                int round = leg * roundsPerLeg + r + 1;
                int slot = 0;
                for (int i = 0; i < size / 2; i++) {
                    Entrant first = turn.get(i);
                    Entrant second = turn.get(size - 1 - i);
                    if (first == null || second == null) {
                        continue;
                    }
                    boolean swapped = (i == 0 && r % 2 == 1) != (leg == 1);
                    Entrant red = swapped ? second : first;
                    Entrant blue = swapped ? first : second;
                    matches.add(new TournamentMatch(ids.get(), round, slot++, false, red, blue, null, null, null));
                }
                turn.add(1, turn.remove(size - 1));
            }
        }
        return List.copyOf(matches);
    }
}
