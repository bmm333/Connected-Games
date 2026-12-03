package com.connectedgames.tournament.application.port.in;

import java.util.Objects;

public record Created<T>(T value,boolean replayed) {
    public Created{
        Objects.requireNonNull(value,"value");
    }
    public static <T> Created<T> fresh(T value){
        return new Created<>(value,false);
    }
    public static <T> Created<T> replay(T value){
        return new Created<>(value,true);
    }
}
