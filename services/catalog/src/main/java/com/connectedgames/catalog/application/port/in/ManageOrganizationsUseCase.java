package com.connectedgames.catalog.application.port.in;

import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;

public interface ManageOrganizationsUseCase {

    Organization create(Caller caller, NewOrganization organization);

    Organization rename(Caller caller, OrganizationId organizationId, String name);
}
