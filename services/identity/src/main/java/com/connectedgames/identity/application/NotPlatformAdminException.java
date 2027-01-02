package com.connectedgames.identity.application;

public class NotPlatformAdminException extends RuntimeException {

    public NotPlatformAdminException() {
        super("Only a platform administrator can do this");
    }
}
