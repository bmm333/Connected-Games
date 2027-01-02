package com.connectedgames.match.adapters.in.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.test.context.DynamicPropertyRegistry;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

final class TestIdentity {

    static final String ISSUER = "connected-games-identity";
    static final String AUDIENCE = "connected-games";
    static final RSAKey KEY = key("one");
    private static final HttpServer JWKS = jwks();

    private TestIdentity() {
    }

    static void trust(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://localhost:" + JWKS.getAddress().getPort() + "/jwks.json");
    }

    static RSAKey key(String id) {
        try {
            return new RSAKeyGenerator(2048).keyID(id).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject(UUID.randomUUID().toString())
                .issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("kind", "USER")
                .claim("playerId", UUID.randomUUID().toString())
                .claim("roles", List.of(Map.of("role", "PLAYER")));
    }

    static String manager(UUID organization) {
        return sign(claims().claim("roles", List.of(Map.of("role", "VENUE_MANAGER",
                "venueId", UUID.randomUUID().toString(), "organizationId", organization.toString()))).build(), KEY);
    }

    static String manager(UUID venue, UUID organization) {
        return sign(claims().claim("roles", List.of(Map.of("role", "VENUE_MANAGER",
                "venueId", venue.toString(), "organizationId", organization.toString()))).build(), KEY);
    }

    static String platformAdmin() {
        return sign(claims().claim("roles", List.of(Map.of("role", "PLATFORM_ADMIN"))).build(), KEY);
    }

    static String player() {
        return sign(claims().build(), KEY);
    }

    static String player(UUID playerId) {
        return sign(claims().claim("playerId", playerId.toString()).build(), KEY);
    }

    static String sign(JWTClaimsSet claims, RSAKey key) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                    claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer jwks() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
