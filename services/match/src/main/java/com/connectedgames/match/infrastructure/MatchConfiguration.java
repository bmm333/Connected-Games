package com.connectedgames.match.infrastructure;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.UUID;
import com.connectedgames.match.application.PublishMatchCompletedService;
import com.connectedgames.match.application.port.in.PublishMatchCompletedUseCase;
import com.connectedgames.match.application.port.out.MatchCompletedOutbox;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import com.connectedgames.match.application.AcknowledgeEventService;
import com.connectedgames.match.application.GetCurrentMatchService;
import com.connectedgames.match.application.GetMatchService;
import com.connectedgames.match.application.GetMatchTimelineService;
import com.connectedgames.match.application.GetSeatRequestService;
import com.connectedgames.match.application.MonitoringService;
import com.connectedgames.match.application.RecordHubPresenceService;
import com.connectedgames.match.application.RecordHubStatusService;
import com.connectedgames.match.application.RecordMatchEventService;
import com.connectedgames.match.application.RecordSeatReplyService;
import com.connectedgames.match.application.SeatService;
import com.connectedgames.match.application.port.in.GetSeatRequestUseCase;
import com.connectedgames.match.application.port.in.RecordHubPresenceUseCase;
import com.connectedgames.match.application.port.in.RecordHubStatusUseCase;
import com.connectedgames.match.application.port.in.RecordSeatReplyUseCase;
import com.connectedgames.match.application.port.out.HubCommands;
import com.connectedgames.match.application.port.out.HubStateRepository;
import com.connectedgames.match.application.port.out.TableActivityRepository;
import com.connectedgames.match.application.port.out.SeatRequestRepository;
import com.connectedgames.match.application.port.in.AcknowledgeEventUseCase;
import com.connectedgames.match.application.port.in.GetCurrentMatchUseCase;
import com.connectedgames.match.application.port.in.GetMatchTimelineUseCase;
import com.connectedgames.match.application.port.in.GetMatchUseCase;
import com.connectedgames.match.application.port.in.RecordMatchEventUseCase;
import com.connectedgames.match.application.port.out.AckPublisher;
import com.connectedgames.match.application.port.out.MatchChangeNotifier;
import com.connectedgames.match.application.port.out.MatchEventRepository;
import com.connectedgames.match.application.port.out.MatchRepository;

@Configuration
class MatchConfiguration{

    @Bean
    GetCurrentMatchUseCase getCurrentMatch(MatchRepository matches){
        return new GetCurrentMatchService(matches);
    }
    @Bean
    GetMatchUseCase getMatch(MatchRepository matches)
    {
        return new GetMatchService(matches);
    }
    @Bean
    GetMatchTimelineUseCase getMatchTimeline(MatchRepository matches,MatchEventRepository events)
    {
        return new GetMatchTimelineService(matches,events);
    }
    @Bean
    RecordMatchEventUseCase recordMatchEvent(MatchEventRepository events, MatchRepository matches,
                                         PlatformTransactionManager transactionManager,
                                         MatchChangeNotifier notifier,MatchCompletedOutbox outbox, Clock clock){
        return new TransactionalRecordMatchEvent(new RecordMatchEventService(events, matches, outbox, UUID::randomUUID,
                clock),
            transactionManager, notifier);
    }
    @Bean
    PublishMatchCompletedUseCase publishMatchCompleted(MatchCompletedOutbox outbox, MatchCompletedPublisher publisher,
                                                   Clock clock, PlatformTransactionManager transactionManager) {
        return new TransactionalPublishMatchCompleted(new PublishMatchCompletedService(outbox, publisher, clock),
                transactionManager);
    }
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    AcknowledgeEventUseCase acknowledgeEvent(AckPublisher publisher, Clock clock) {
        return new AcknowledgeEventService(publisher, clock);
    }

    @Bean
    SeatService seatService(SeatRequestRepository requests, HubStateRepository hubs, HubCommands commands, Clock clock) {
        return new SeatService(requests, hubs, commands, clock, UUID::randomUUID);
    }

    @Bean
    GetSeatRequestUseCase getSeatRequest(SeatRequestRepository requests, Clock clock) {
        return new GetSeatRequestService(requests, clock);
    }

    @Bean
    RecordSeatReplyUseCase recordSeatReply(SeatRequestRepository requests) {
        return new RecordSeatReplyService(requests);
    }

    @Bean
    RecordHubPresenceUseCase recordHubPresence(HubStateRepository hubs, Clock clock) {
        return new RecordHubPresenceService(hubs, clock);
    }

    @Bean
    RecordHubStatusUseCase recordHubStatus(HubStateRepository hubs, Clock clock) {
        return new RecordHubStatusService(hubs, clock);
    }

    @Bean
    MonitoringService monitoring(HubStateRepository hubs, TableActivityRepository tables, Clock clock) {
        return new MonitoringService(hubs, tables, clock);
    }
}
