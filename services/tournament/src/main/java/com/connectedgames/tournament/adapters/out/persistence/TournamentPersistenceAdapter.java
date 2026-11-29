package com.connectedgames.tournament.adapters.out.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.TournamentSearch;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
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
        parameters.put("draft", TournamentStatus.DRAFT);
        if (search.draftsOf().isEmpty()) {
            conditions.add("t.status <> :draft");
        } else {
            conditions.add("(t.status <> :draft or t.organizationId in :draftsOf)");
            parameters.put("draftsOf", search.draftsOf().stream().map(OrganizationId::value).toList());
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
            conditions.add("t.venueId = :venueId");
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
        TypedQuery<TournamentEntity> query = entityManager.createQuery("select t from TournamentEntity t where "
                + String.join(" and ", conditions) + " order by t.createdAt desc, t.id", TournamentEntity.class);
        parameters.forEach(query::setParameter);
        Page page = search.page();
        return query.setFirstResult(page.offset()).setMaxResults(page.limit()).getResultList().stream()
                .map(TournamentEntity::toDomain)
                .toList();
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
