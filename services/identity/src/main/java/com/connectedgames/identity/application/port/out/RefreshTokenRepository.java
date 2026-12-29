package com.connectedgames.identity.application.port.out;

import java.time.Instant;
import java.util.Optional;

import com.connectedgames.identity.domain.session.RefreshToken;

public interface RefreshTokenRepository{
    void save(RefreshToken token);
    Optional<RefreshToken> findByHash(String tokenHash);
    void recordSuccessor(String tokenHash, String successorHash);
    boolean claimRetry(String tokenHash, Instant at);
    void invalidate(String tokenHash, Instant at);
}
