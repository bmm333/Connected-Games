package com.connectedgames.match.domain.seat;

public record JoinCode(String value) {

    public static final int MAX_LENGTH = 64;

    public JoinCode {
        if (value == null) {
            throw new IllegalArgumentException("joinCode is mandatory");
        }
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > MAX_LENGTH) {
            throw new IllegalArgumentException("joinCode must have 1 to " + MAX_LENGTH + " characters");
        }
    }
}
