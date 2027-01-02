package com.connectedgames.match.application;

public class NotAManagerException extends RuntimeException {

    public NotAManagerException() {
        super("Only a manager of the venue or the platform admin can see this");
    }
}
