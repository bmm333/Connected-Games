package com.connectedgames.tournament.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.TournamentSearch;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

final class InMemoryTournamentRepository implements TournamentRepository {

    private final Map<TournamentId, Tournament> store = new LinkedHashMap<>();
    private final List<TournamentId> lockedLoads = new ArrayList<>();
    private int saves;
    private int deletes;

    int saves() {
        return saves;
    }

    int deletes() {
        return deletes;
    }

    List<TournamentId> lockedLoads() {
        return List.copyOf(lockedLoads);
    }

    @Override
    public Optional<Tournament> findById(TournamentId id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public Optional<Tournament> findByIdForUpdate(TournamentId id) {
        Optional<Tournament> found = findById(id);
        found.ifPresent(tournament -> lockedLoads.add(tournament.id()));
        return found;
    }

    @Override
    public Optional<Tournament> findByTournamentMatchIdForUpdate(TournamentMatchId id) {
        Optional<Tournament> found = store.values().stream()
                .filter(tournament -> tournament.bracket() != null && tournament.bracket().find(id).isPresent())
                .findFirst();
        found.ifPresent(tournament -> lockedLoads.add(tournament.id()));
        return found;
    }

    Tournament holding(TournamentMatchId id) {
        return store.values().stream()
                .filter(tournament -> tournament.bracket() != null && tournament.bracket().find(id).isPresent())
                .findFirst()
                .orElseThrow();
    }

    @Override
    public List<Tournament> search(TournamentSearch search) {
        List<Tournament> found = store.values().stream()
                .filter(tournament -> search.status() == null || tournament.status() == search.status())
                .filter(tournament -> search.gameTypeId() == null
                        || tournament.setup().gameTypeId().equals(search.gameTypeId()))
                .filter(tournament -> search.venueId() == null
                        || tournament.details().venueIds().contains(search.venueId()))
                .filter(tournament -> search.organizationId() == null
                        || tournament.organizationId().equals(search.organizationId()))
                .filter(tournament -> search.registeredPlayer() == null || tournament.registrations().stream()
                        .anyMatch(registration -> registration.hasPlayer(search.registeredPlayer())))
                .filter(tournament -> tournament.status() != TournamentStatus.DRAFT || search.allDrafts()
                        || tournament.details().venueIds().stream()
                                .anyMatch(venue -> tournament.organizationId().equals(search.draftsAt().get(venue))))
                .sorted(Comparator.comparing(Tournament::createdAt).reversed()
                        .thenComparing(tournament -> tournament.id().value()))
                .toList();
        return search.page().slice(found);
    }

    @Override
    public void save(Tournament tournament) {
        saves++;
        store.put(tournament.id(), tournament);
    }

    @Override
    public void delete(TournamentId id) {
        deletes++;
        store.remove(id);
    }
}
