package com.connectedgames.match.application;

public class NotAPlayerException extends RuntimeException {

    public NotAPlayerException() {
        super("Only a player can take or leave a seat");
    }
}
