package com.connectedgames.tournament.adapters.out.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.TournamentSearch;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

@Component
@Transactional
class TournamentPersistenceAdapter implements TournamentRepository {

    private final TournamentJpaRepository jpa;
    private final EntityManager entityManager;

    TournamentPersistenceAdapter(TournamentJpaRepository jpa, EntityManager entityManager) {
        this.jpa = jpa;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Tournament> findById(TournamentId id) {
        return jpa.findById(id.value()).map(TournamentEntity::toDomain);
    }

    @Override
    public Optional<Tournament> findByIdForUpdate(TournamentId id) {
        return jpa.findByIdForUpdate(id.value()).map(TournamentEntity::toDomain);
    }

    @Override
    public Optional<Tournament> findByTournamentMatchIdForUpdate(TournamentMatchId id) {
        return jpa.findByMatchIdForUpdate(id.value()).map(TournamentEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Tournament> search(TournamentSearch search) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> parameters = new HashMap<>();
        if (!search.allDrafts()) {
            parameters.put("draft", TournamentStatus.DRAFT);
            conditions.add(draftsCondition(search.draftsAt(), parameters));
        }
        if (search.status() != null) {
            conditions.add("t.status = :status");
            parameters.put("status", search.status());
        }
        if (search.gameTypeId() != null) {
            conditions.add("t.gameTypeId = :gameTypeId");
            parameters.put("gameTypeId", search.gameTypeId().value());
        }
        if (search.venueId() != null) {
            conditions.add(":venueId member of t.venueIds");
            parameters.put("venueId", search.venueId().value());
        }
        if (search.organizationId() != null) {
            conditions.add("t.organizationId = :organizationId");
            parameters.put("organizationId", search.organizationId().value());
        }
        if (search.registeredPlayer() != null) {
            conditions.add("exists (select 1 from RegistrationEntity r join r.members m "
                    + "where r.tournament = t and m.playerId = :player)");
            parameters.put("player", search.registeredPlayer().value());
        }
        String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        TypedQuery<TournamentEntity> query = entityManager.createQuery("select t from TournamentEntity t" + where
                + " order by t.createdAt desc, t.id", TournamentEntity.class);
        parameters.forEach(query::setParameter);
        Page page = search.page();
        return query.setFirstResult(page.offset()).setMaxResults(page.limit()).getResultList().stream()
                .map(TournamentEntity::toDomain)
                .toList();
    }

    private static String draftsCondition(Map<VenueId, OrganizationId> draftsAt, Map<String, Object> parameters) {
        Map<OrganizationId, List<UUID>> venuesByOrganization = draftsAt.entrySet().stream()
                .collect(Collectors.groupingBy(Map.Entry::getValue,
                        Collectors.mapping(entry -> entry.getKey().value(), Collectors.toList())));
        List<String> visible = new ArrayList<>();
        visible.add("t.status <> :draft");
        int index = 0;
        for (Map.Entry<OrganizationId, List<UUID>> entry : venuesByOrganization.entrySet()) {
            visible.add("(t.organizationId = :draftOrganization" + index + " and exists (select 1 from "
                    + "TournamentEntity d join d.venueIds v where d.id = t.id and v in :draftVenues" + index + "))");
            parameters.put("draftOrganization" + index, entry.getKey().value());
            parameters.put("draftVenues" + index, entry.getValue());
            index++;
        }
        return "(" + String.join(" or ", visible) + ")";
    }

    @Override
    public void save(Tournament tournament) {
        Optional<TournamentEntity> existing = jpa.findById(tournament.id().value());
        if (existing.isPresent()) {
            existing.get().apply(tournament);
            return;
        }
        TournamentEntity row = new TournamentEntity();
        row.apply(tournament);
        entityManager.persist(row);
    }

    @Override
    public void delete(TournamentId id) {
        jpa.deleteById(id.value());
    }
}
