package com.connectedgames.tournament.application;

public class IdempotencyKeyReusedException extends RuntimeException{
    public IdempotencyKeyReusedException(){
        super("The idempotency-key was already used with a different request");
    }
}
