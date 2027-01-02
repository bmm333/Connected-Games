package com.connectedgames.catalog.application;

import java.util.UUID;
import java.util.function.Supplier;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageOrganizationsUseCase;
import com.connectedgames.catalog.application.port.in.NewOrganization;
import com.connectedgames.catalog.application.port.out.OrganizationRepository;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;

public final class ManageOrganizationsService implements ManageOrganizationsUseCase {

    private final OrganizationRepository organizations;
    private final Supplier<UUID> ids;

    public ManageOrganizationsService(OrganizationRepository organizations, Supplier<UUID> ids) {
        this.organizations = organizations;
        this.ids = ids;
    }

    @Override
    public Organization create(Caller caller, NewOrganization request) {
        Access.requirePlatformAdmin(caller);
        Organization organization = Valid.of(() -> new Organization(new OrganizationId(ids.get()), request.name()));
        organizations.save(organization);
        return organization;
    }

    @Override
    public Organization rename(Caller caller, OrganizationId organizationId, String name) {
        Access.requirePlatformAdmin(caller);
        Organization organization = organizations.findByIdForUpdate(organizationId)
                .orElseThrow(() -> new NotFoundException("Organization " + organizationId.value() + " does not exist"));
        Organization renamed = Valid.of(() -> new Organization(organization.id(), name));
        organizations.save(renamed);
        return renamed;
    }
}
