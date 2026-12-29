package com.connectedgames.identity.application;

public class OwnAdminRoleException extends RuntimeException {

    public OwnAdminRoleException() {
        super("A platform administrator cannot remove its own PLATFORM_ADMIN role");
    }
}
