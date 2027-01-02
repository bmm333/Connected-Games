package com.connectedgames.tournament.adapters.in.mqtt;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;

public final class MatchCompletedListener {

    private static final Logger log = LoggerFactory.getLogger(MatchCompletedListener.class);

    private final ApplyMatchCompletedUseCase matches;
    private final MatchCompletedParser parser = new MatchCompletedParser();

    public MatchCompletedListener(ApplyMatchCompletedUseCase matches) {
        this.matches = matches;
    }

    public void onMessage(String payload) {
        try {
            onQueueMessage(payload);
        } catch (UnreadableMessageException e) {
            log.warn("MatchCompleted dropped: {}", e.getMessage());
        }
    }

    public void onQueueMessage(String payload) {
        CompletedMatch event = parser.parse(payload);
        UUID match = event.matchId().value();
        switch (matches.apply(event)) {
            case MatchCompletedResult.Applied applied ->
                    log.info("Match {} recorded in tournament {}", match, applied.tournamentId().value());
            case MatchCompletedResult.Unchanged unchanged ->
                    log.debug("Match {} was already recorded in tournament {}", match,
                            unchanged.tournamentId().value());
            case MatchCompletedResult.Rejected rejected ->
                    log.warn("Match {} kept as a rejected result of tournament {}: {}", match,
                            rejected.tournamentId().value(), rejected.reason());
            case MatchCompletedResult.Ignored ignored ->
                    log.debug("Match {} ignored: {}", match, ignored.reason());
            case MatchCompletedResult.Discarded discarded ->
                    log.warn("Match {} discarded: {}", match, discarded.reason());
        }
    }
}
