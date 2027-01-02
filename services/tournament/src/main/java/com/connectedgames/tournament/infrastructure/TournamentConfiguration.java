package com.connectedgames.tournament.infrastructure;

import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import com.connectedgames.tournament.adapters.in.mqtt.MatchCompletedListener;
import com.connectedgames.tournament.adapters.out.catalog.CatalogGameTypes;
import com.connectedgames.tournament.adapters.out.catalog.CatalogTables;
import com.connectedgames.tournament.adapters.out.catalog.CatalogVenues;
import com.connectedgames.tournament.application.ApplyMatchCompletedService;
import com.connectedgames.tournament.application.ChooseTablesService;
import com.connectedgames.tournament.application.ManageRegistrationsService;
import com.connectedgames.tournament.application.ManageTournamentService;
import com.connectedgames.tournament.application.QueryTournamentsService;
import com.connectedgames.tournament.application.RecordResultService;
import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.ChooseTablesUseCase;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.RejectedResults;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.VenueCatalog;

@Configuration
@EnableScheduling
class TournamentConfiguration {

    private static final Duration CATALOG_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(),Duration.ofNanos(1_000));
    }

    @Bean
    GameTypeCatalog gameTypeCatalog(@Value("${tournament.catalog.url}") String catalogUrl) {
        return new CatalogGameTypes(catalog(catalogUrl));
    }

    @Bean
    VenueCatalog venueCatalog(@Value("${tournament.catalog.url}") String catalogUrl) {
        return new CatalogVenues(catalog(catalogUrl));
    }

    @Bean
    TableCatalog tableCatalog(@Value("${tournament.catalog.url}") String catalogUrl) {
        return new CatalogTables(catalog(catalogUrl));
    }

    private static RestClient catalog(String catalogUrl) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(CATALOG_TIMEOUT);
        requests.setReadTimeout(CATALOG_TIMEOUT);
        return RestClient.builder().baseUrl(catalogUrl).requestFactory(requests).build();
    }

    @Bean
    ChooseTablesUseCase chooseTables(TournamentRepository tournaments, VenueCatalog venues, TableCatalog tables,
                                     PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(ChooseTablesUseCase.class,
                new ChooseTablesService(tournaments, venues, tables), transactions);
    }

    @Bean
    ManageTournamentUseCase manageTournament(TournamentRepository tournaments, GameTypeCatalog gameTypes,
                                             VenueCatalog venues, Clock clock, IdempotencyRecords records,
                                             PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(ManageTournamentUseCase.class,
                new ManageTournamentService(tournaments, gameTypes, venues, clock, UUID::randomUUID,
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
    ApplyMatchCompletedUseCase applyMatchCompleted(TournamentRepository tournaments, RejectedResults rejected,
                                                   Clock clock, PlatformTransactionManager transactions) {
        return TransactionalUseCases.write(ApplyMatchCompletedUseCase.class,
                new ApplyMatchCompletedService(tournaments, rejected, clock), transactions);
    }

    @Bean
    MatchCompletedListener matchCompletedListener(ApplyMatchCompletedUseCase matches) {
        return new MatchCompletedListener(matches);
    }

    @Bean
    QueryTournamentsUseCase queryTournaments(TournamentRepository tournaments, RejectedResults rejected,
                                             PlatformTransactionManager transactions) {
        return TransactionalUseCases.read(QueryTournamentsUseCase.class,
                new QueryTournamentsService(tournaments, rejected), transactions);
    }
}
