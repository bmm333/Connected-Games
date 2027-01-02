package com.connectedgames.catalog.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.connectedgames.catalog.application.port.out.OrganizationRepository;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;

class InMemoryOrganizationRepository implements OrganizationRepository {

    private final List<Organization> organizations = new ArrayList<>();

    @Override
    public Optional<Organization> findById(OrganizationId id) {
        return organizations.stream().filter(o -> o.id().equals(id)).findFirst();
    }

    @Override
    public Optional<Organization> findByIdForUpdate(OrganizationId id) {
        return findById(id);
    }

    @Override
    public List<Organization> findAll() {
        return organizations.stream().sorted(Comparator.comparing(Organization::name)).toList();
    }

    @Override
    public void save(Organization organization) {
        organizations.removeIf(o -> o.id().equals(organization.id()));
        organizations.add(organization);
    }
}
