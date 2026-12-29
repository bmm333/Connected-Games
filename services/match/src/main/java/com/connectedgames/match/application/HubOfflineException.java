package com.connectedgames.match.application;

public class HubOfflineException extends RuntimeException {

    public HubOfflineException() {
        super("The hub of the venue is offline, nobody can take a seat now");
    }
}
