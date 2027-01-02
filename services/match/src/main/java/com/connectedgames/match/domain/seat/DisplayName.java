package com.connectedgames.match.domain.seat;

public record DisplayName(String value) {

    public static final int MAX_LENGTH = 40;

    public DisplayName {
        if (value == null) {
            throw new IllegalArgumentException("displayName is mandatory");
        }
        value = value.strip();
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > MAX_LENGTH) {
            throw new IllegalArgumentException("displayName must have 1 to " + MAX_LENGTH + " characters");
        }
        if (value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("displayName cannot have control characters");
        }
    }
}
