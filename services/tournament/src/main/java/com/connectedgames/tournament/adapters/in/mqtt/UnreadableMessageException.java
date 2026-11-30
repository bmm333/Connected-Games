package com.connectedgames.tournament.adapters.in.mqtt;

final class UnreadableMessageException extends RuntimeException {

    UnreadableMessageException(String message) {
        super(message);
    }
}
