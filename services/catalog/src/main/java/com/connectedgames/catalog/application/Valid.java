package com.connectedgames.catalog.application;

import java.util.function.Supplier;

final class Valid {

    private Valid() {
    }

    static <T> T of(Supplier<T> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }
}
