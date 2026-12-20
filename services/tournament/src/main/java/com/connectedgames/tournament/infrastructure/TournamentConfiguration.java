package com.connectedgames.tournament.infrastructure;

import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import com.connectedgames.tournament.adapters.in.mqtt.MatchCompletedListener;
import com.connectedgames.tournament.adapters.out.catalog.CatalogGameTypes;
import com.connectedgames.tournament.application.ApplyMatchCompletedService;
import com.connectedgames.tournament.application.ManageRegistrationsService;
import com.connectedgames.tournament.application.ManageTournamentService;
import com.connectedgames.tournament.application.QueryTournamentsService;
import com.connectedgames.tournament.application.RecordResultService;
import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.TournamentRepository;

@Configuration
@EnableScheduling
class TournamentConfiguration {

    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(),Duration.ofNanos(1_000));
    }

    @Bean
    GameTypeCatalog gameTypeCatalog(@Value("${tournament.catalog.url}") String catalogUrl) {
        return new CatalogGameTypes(RestClient.builder().baseUrl(catalogUrl).build());
    }

    @Bean
    ManageTournamentUseCase manageTournament(TournamentRepository tournaments, GameTypeCatalog gameTypes,
                                             Clock clock, IdempotencyRecords records,
                                             PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(ManageTournamentUseCase.class,
                new ManageTournamentService(tournaments, gameTypes, clock, UUID::randomUUID,
                        RandomGenerator.getDefault(), records),
                transactions);
    }

    @Bean
    ManageRegistrationsUseCase manageRegistrations(TournamentRepository tournaments, Clock clock,
                                                   IdempotencyRecords records,
                                                   PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(ManageRegistrationsUseCase.class,
                new ManageRegistrationsService(tournaments, clock, UUID::randomUUID, records), transactions);
    }

    @Bean
    IdempotencyPurge idempotencyPurge(IdempotencyRecords records, Clock clock) {
        return new IdempotencyPurge(records, clock);
    }

    @Bean
    RecordResultUseCase recordResult(TournamentRepository tournaments, Clock clock,
                                     PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(RecordResultUseCase.class, new RecordResultService(tournaments, clock),
                transactions);
    }

    @Bean
    ApplyMatchCompletedUseCase applyMatchCompleted(TournamentRepository tournaments, Clock clock,
                                                   PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(ApplyMatchCompletedUseCase.class,
                new ApplyMatchCompletedService(tournaments, clock), transactions);
    }

    @Bean
    MatchCompletedListener matchCompletedListener(ApplyMatchCompletedUseCase matches) {
        return new MatchCompletedListener(matches);
    }

    @Bean
    QueryTournamentsUseCase queryTournaments(TournamentRepository tournaments,
                                             PlatformTransactionManager transactions) {
        return TransactionalUseCases.read(QueryTournamentsUseCase.class, new QueryTournamentsService(tournaments),
                transactions);
    }
}
