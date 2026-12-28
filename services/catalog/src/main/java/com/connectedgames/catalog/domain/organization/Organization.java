package com.connectedgames.catalog.domain.organization;

import java.util.Objects;

import com.connectedgames.catalog.domain.OrganizationId;

public record Organization(OrganizationId id, String name) {

    public static final int MAX_NAME_LENGTH = 80;

    public Organization {
        Objects.requireNonNull(id, "id");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Name of the organization is mandatory");
        }
        name = name.strip();
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Name of the organization is longer than " + MAX_NAME_LENGTH + " characters");
        }
        if (name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Name of the organization has control characters");
        }
    }
}
