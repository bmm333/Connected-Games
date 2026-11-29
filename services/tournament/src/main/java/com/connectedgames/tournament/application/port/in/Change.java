package com.connectedgames.tournament.application.port.in;

import java.util.Objects;

public sealed interface Change<T> {

    T applyTo(T current);

    static <T> Change<T> keep() {
        return new Keep<>();
    }

    static <T> Change<T> to(T value) {
        return new To<>(value);
    }

    static <T> Change<T> clear() {
        return new Clear<>();
    }

    record Keep<T>() implements Change<T> {

        @Override
        public T applyTo(T current) {
            return current;
        }
    }

    record To<T>(T value) implements Change<T> {

        public To {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public T applyTo(T current) {
            return value;
        }
    }

    record Clear<T>() implements Change<T> {

        @Override
        public T applyTo(T current) {
            return null;
        }
    }
}
