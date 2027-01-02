package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.application.port.out.OrganizationRepository;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
class OrganizationPersistenceAdapter implements OrganizationRepository {

    private final OrganizationJpaRepository jpa;

    OrganizationPersistenceAdapter(OrganizationJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Organization> findById(OrganizationId id) {
        return jpa.findById(id.value()).map(OrganizationEntity::toDomain);
    }

    @Override
    public Optional<Organization> findByIdForUpdate(OrganizationId id) {
        return jpa.findByIdForUpdate(id.value()).map(OrganizationEntity::toDomain);
    }

    @Override
    public List<Organization> findAll() {
        return jpa.findAllByOrderByName().stream().map(OrganizationEntity::toDomain).toList();
    }

    @Override
    public void save(Organization organization) {
        jpa.saveAndFlush(OrganizationEntity.from(organization));
    }
}
