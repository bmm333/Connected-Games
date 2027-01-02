package com.connectedgames.catalog.domain.table;

import java.util.Objects;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

/**
 *  Token printed on QR, safe on URL, Unique for the whole platform
 * */

public record QrCode(String value) {
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{8,32}");
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int RANDOM_LENGTH = 12;

    public QrCode {
        Objects.requireNonNull(value,"value");
        if(!FORMAT.matcher(value).matches())
            throw new IllegalArgumentException("QR Code not valid: " + value);
    }

    public static QrCode random(RandomGenerator random) {
        StringBuilder code = new StringBuilder(RANDOM_LENGTH);
        for (int i = 0; i < RANDOM_LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return new QrCode(code.toString());
    }
}
