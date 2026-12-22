package com.connectedgames.stats.adapters.in.mqtt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.connectedgames.stats.application.port.in.RecordMatchCompletedUseCase;
import com.connectedgames.stats.application.port.in.RecordOutcome;
import com.connectedgames.stats.domain.result.MatchResult;

public class MatchCompletedListener {
    private static final Logger log = 
    LoggerFactory.getLogger(MatchCompletedListener.class);
    private final RecordMatchCompletedUseCase record;
    private final MatchCompletedParser parser= new MatchCompletedParser();

    public MatchCompletedListener(RecordMatchCompletedUseCase record)
    {
        this.record=record;
    }
    /** From the broker: it has no place for a message nobody can read, it would send it again and again. */
    public void onMessage(String payload){
        try{
            onQueueMessage(payload);
        } catch (UnreadableMessageException e){
            log.warn("MatchCompleted dropped: {}", e.getMessage());
        }
    }
    /**
     * From an SQS queue (ADR016): every error goes up, also a message nobody can read. The queue does not delete it,
     * and after the last try moves it to the dead letter queue, where it is kept to be looked at.
     */
    public void onQueueMessage(String payload){
        MatchResult result=parser.parse(payload);
        RecordOutcome outcome=record.record(result);
        log.info("MatchCompleted of match {}: {}", result.id().value(),outcome);
        //others not caught. client disconect and broker send again.
    }
}
