package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.application.port.out.VenueRepository;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Implements the VenueRepository port with JPA. */
@Component
class VenuePersistenceAdapter implements VenueRepository {

    private final VenueJpaRepository jpa;

    VenuePersistenceAdapter(VenueJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Venue> findById(VenueId id) {
        return jpa.findById(id.value()).map(VenueEntity::toDomain);
    }

    @Override
    public Optional<Venue> findByIdForUpdate(VenueId id) {
        return jpa.findByIdForUpdate(id.value()).map(VenueEntity::toDomain);
    }

    @Override
    public void save(Venue venue) {
        jpa.saveAndFlush(VenueEntity.from(venue));
    }

    @Override
    public void delete(VenueId id) {
        jpa.deleteById(id.value());
        jpa.flush();
    }

    @Override
    public List<Venue> findAll(Optional<String> city, Optional<OrganizationId> organizationId) {
        Optional<UUID> organization = organizationId.map(OrganizationId::value);
        List<VenueEntity> rows;
        if (city.isPresent() && organization.isPresent()) {
            rows = jpa.findByCityIgnoreCaseAndOrganizationIdOrderByName(city.get(), organization.get());
        } else if (city.isPresent()) {
            rows = jpa.findByCityIgnoreCaseOrderByName(city.get());
        } else if (organization.isPresent()) {
            rows = jpa.findByOrganizationIdOrderByName(organization.get());
        } else {
            rows = jpa.findAllByOrderByName();
        }
        return rows.stream().map(VenueEntity::toDomain).toList();
    }
}
