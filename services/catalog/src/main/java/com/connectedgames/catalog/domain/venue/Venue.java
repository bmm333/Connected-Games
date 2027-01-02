package com.connectedgames.catalog.domain.venue;

import com.connectedgames.catalog.domain.OrganizationId;

import java.util.Objects;

public record Venue(VenueId id,OrganizationId organizationId,String name,String address,String city,VenueType type) {
    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_ADDRESS_LENGTH = 120;
    public static final int MAX_CITY_LENGTH = 60;

    public Venue{
        Objects.requireNonNull(id,"id");
        Objects.requireNonNull(organizationId,"organizationId");
        Objects.requireNonNull(type,"type");
        name = text(name, "Local Name", MAX_NAME_LENGTH);
        address = text(address, "Local Address", MAX_ADDRESS_LENGTH);
        city = text(city, "Local City Name", MAX_CITY_LENGTH);
    }

    private static String text(String value, String what, int maxLength) {
        if(value==null || value.isBlank()) throw new IllegalArgumentException(what + " is mandatory");
        String stripped = value.strip();
        if(stripped.codePointCount(0, stripped.length()) > maxLength)
            throw new IllegalArgumentException(what + " is longer than " + maxLength + " characters");
        if(stripped.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException(what + " has control characters");
        return stripped;
    }
}
