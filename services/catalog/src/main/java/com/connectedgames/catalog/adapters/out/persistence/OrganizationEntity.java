package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "organization")
class OrganizationEntity {

    @Id
    private UUID id;
    private String name;

    protected OrganizationEntity() {
    }

    static OrganizationEntity from(Organization organization) {
        OrganizationEntity entity = new OrganizationEntity();
        entity.id = organization.id().value();
        entity.name = organization.name();
        return entity;
    }

    Organization toDomain() {
        return new Organization(new OrganizationId(id), name);
    }
}
