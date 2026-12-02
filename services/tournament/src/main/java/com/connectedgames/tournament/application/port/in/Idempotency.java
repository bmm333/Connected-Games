package com.connectedgames.tournament.application.port.in;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

public record Idempotency(String subject,UUID key,String fingerprint) {
    public static final Duration WINDOW = Duration.ofHours(24);

    public Idempotency{
        Objects.requireNonNull(subject,"subject");
        Objects.requireNonNull(key,"key");
        Objects.requireNonNull(fingerprint,"fingerprint");
        if(subject.isBlank()){
            throw new IllegalArgumentException("The subject of an Idempotency key cannot be blank");
        }
    }
}
