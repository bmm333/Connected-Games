package com.connectedgames.catalog.application.port.out;

public class MatchUnavailableException extends RuntimeException {

    public MatchUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
