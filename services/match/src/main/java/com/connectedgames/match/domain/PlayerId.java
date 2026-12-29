package com.connectedgames.match.domain;

public record PlayerId(String value) {

    public static final int MAX_LENGTH = 64;

    public PlayerId {
        if (!fits(value)) {
            throw new IllegalArgumentException("A player id has 1 to " + MAX_LENGTH + " characters");
        }
    }

    public static boolean fits(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_LENGTH;
    }
}
