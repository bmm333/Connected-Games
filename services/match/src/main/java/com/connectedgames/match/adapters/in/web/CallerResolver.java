package com.connectedgames.match.adapters.in.web;

import org.springframework.security.oauth2.jwt.Jwt;

import com.connectedgames.match.application.port.in.Caller;

final class CallerResolver {

    private CallerResolver() {
    }

    static Caller of(Jwt token) {
        return new Caller(token.getClaimAsString("kind"), token.getClaimAsString("playerId"));
    }
}
