package com.connectedgames.identity.application;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.connectedgames.identity.application.port.out.SessionRepository;
import com.connectedgames.identity.domain.session.Session;
import com.connectedgames.identity.domain.session.SessionId;

class InMemorySessionRepository implements SessionRepository {
    private final Map<SessionId, Session> sessions = new HashMap<>();
    private Runnable afterNextRead = () -> {};

    @Override
    public void save(Session session)
    {
        sessions.put(session.id(), session);
    }

    @Override
    public Optional<Session> findById(SessionId id)
    {
        Optional<Session> found = Optional.ofNullable(sessions.get(id));
        Runnable action = afterNextRead;
        afterNextRead = () -> {};
        action.run();
        return found;
    }

    @Override
    public boolean extend(SessionId id, Instant refreshExpiresAt, Instant now)
    {
        Session stored = sessions.get(id);
        if (stored == null || !stored.isActive(now))
        {
            return false;
        }
        sessions.put(id, new Session(stored.id(), stored.kind(), stored.subjectId(), stored.startedAt(),
                refreshExpiresAt, null));
        return true;
    }

    void afterNextRead(Runnable action)
    {
        afterNextRead = action;
    }

    @Override
    public List<Session> findBySubject(UUID subjectId)
    {
        return sessions.values().stream().filter(s -> s.subjectId().equals(subjectId)).toList();
    }

    int count() { return sessions.size(); }
}
