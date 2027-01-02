package com.connectedgames.catalog.application.port.out;

import java.util.List;
import java.util.Optional;

import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;

public interface OrganizationRepository {

    Optional<Organization> findById(OrganizationId id);

    Optional<Organization> findByIdForUpdate(OrganizationId id);

    List<Organization> findAll();

    void save(Organization organization);
}
