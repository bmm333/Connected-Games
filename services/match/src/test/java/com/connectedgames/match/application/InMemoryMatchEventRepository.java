package com.connectedgames.match.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.connectedgames.match.application.port.out.MatchEventRepository;
import com.connectedgames.match.domain.EventId;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.event.MatchEvent;

class InMemoryMatchEventRepository implements MatchEventRepository {

    private final List<MatchEvent> saved = new ArrayList<>();
    final Map<EventId, Instant> receivedAt = new HashMap<>();

    @Override
    public boolean existsById(EventId id) {
        return saved.stream().anyMatch(e -> e.id().equals(id));
    }

    @Override
    public boolean existsByMatchAndSeq(VenueId venueId, MatchId matchId, int seq) {
        return saved.stream().anyMatch(e -> e.venueId().equals(venueId) && e.matchId().equals(matchId) && e.seq() == seq);
    }

    @Override
    public void save(MatchEvent event, Instant at) {
        saved.add(event);
        receivedAt.put(event.id(), at);
    }

    @Override
    public List<MatchEvent> findByMatchId(VenueId venueId, MatchId matchId) {
        return saved.stream()
                .filter(e -> e.venueId().equals(venueId) && e.matchId().equals(matchId))
                .sorted(Comparator.comparingInt(MatchEvent::seq))
                .toList();
    }

    int count() {
        return saved.size();
    }
}
