package com.connectedgames.identity.application;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.connectedgames.identity.application.port.out.RefreshTokenRepository;
import com.connectedgames.identity.domain.session.RefreshToken;

class InMemoryRefreshTokenRepository implements RefreshTokenRepository {
    private final Map<String, RefreshToken> tokens = new HashMap<>();

    @Override
    public void save(RefreshToken token)
    {
        RefreshToken stored = tokens.get(token.tokenHash());
        if (token.isUsed() && stored != null && stored.isUsed()) {
            throw new InvalidRefreshTokenException();
        }
        tokens.put(token.tokenHash(), token);
    }

    @Override
    public Optional<RefreshToken> findByHash(String tokenHash)
    {
        return Optional.ofNullable(tokens.get(tokenHash));
    }

    @Override
    public void recordSuccessor(String tokenHash, String successorHash)
    {
        RefreshToken t = tokens.get(tokenHash);
        tokens.put(tokenHash, new RefreshToken(t.tokenHash(), t.sessionId(), t.issuedAt(), t.usedAt(), successorHash,
                t.retriedAt()));
    }

    @Override
    public boolean claimRetry(String tokenHash, Instant at)
    {
        RefreshToken t = tokens.get(tokenHash);
        if (t.retriedAt() != null) {
            return false;
        }
        tokens.put(tokenHash, new RefreshToken(t.tokenHash(), t.sessionId(), t.issuedAt(), t.usedAt(), t.replacedBy(), at));
        return true;
    }

    @Override
    public void invalidate(String tokenHash, Instant at)
    {
        RefreshToken t = tokens.get(tokenHash);
        tokens.put(tokenHash, new RefreshToken(t.tokenHash(), t.sessionId(), t.issuedAt(),
                t.usedAt() == null ? at : t.usedAt(), t.replacedBy(), t.retriedAt() == null ? at : t.retriedAt()));
    }

    void useBehindTheService(String tokenHash, Instant at)
    {
        RefreshToken t = tokens.get(tokenHash);
        tokens.put(tokenHash, t.used(at));
    }

    int count() { return tokens.size(); }
}
