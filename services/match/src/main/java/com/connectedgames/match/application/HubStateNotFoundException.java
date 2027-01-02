package com.connectedgames.match.application;

public class HubStateNotFoundException extends RuntimeException {

    public HubStateNotFoundException() {
        super("The hub of this venue never connected");
    }
}
