package com.connectedgames.catalog.infrastructure;

import com.connectedgames.catalog.adapters.out.match.MatchLiveMatches;
import com.connectedgames.catalog.application.BrowseCatalogService;
import com.connectedgames.catalog.application.ManageGameTypesService;
import com.connectedgames.catalog.application.ManageOrganizationsService;
import com.connectedgames.catalog.application.ManageVenuesService;
import com.connectedgames.catalog.application.ManageTablesService;
import com.connectedgames.catalog.application.ResolveTableByCodeService;
import com.connectedgames.catalog.application.port.in.BrowseCatalogUseCase;
import com.connectedgames.catalog.application.port.in.ManageGameTypesUseCase;
import com.connectedgames.catalog.application.port.in.ManageOrganizationsUseCase;
import com.connectedgames.catalog.application.port.in.ManageVenuesUseCase;
import com.connectedgames.catalog.application.port.in.ManageTablesUseCase;
import com.connectedgames.catalog.application.port.in.ResolveTableByCodeUseCase;
import com.connectedgames.catalog.application.port.out.GameTypeRepository;
import com.connectedgames.catalog.application.port.out.LiveMatches;
import com.connectedgames.catalog.application.port.out.OrganizationRepository;
import com.connectedgames.catalog.application.port.out.SensorRepository;
import com.connectedgames.catalog.application.port.out.TableRepository;
import com.connectedgames.catalog.application.port.out.VenueRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.transaction.TransactionManager;
import org.springframework.web.client.RestClient;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.UUID;

/**
 * Creates the use cases. The app layer has no Spring,
 * so this is the only place where Spring sees it
 */
@Configuration
class CatalogConfiguration {

    private static final Duration MATCH_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    BrowseCatalogUseCase browseCatalog(VenueRepository venues, TableRepository tables, GameTypeRepository gameTypes,
                                       SensorRepository sensors, OrganizationRepository organizations) {
        return new BrowseCatalogService(venues, tables, gameTypes, sensors, organizations);
    }

    @Bean
    ResolveTableByCodeUseCase resolveTableByCode(TableRepository tables, VenueRepository venues, GameTypeRepository gameTypes) {
        return new ResolveTableByCodeService(tables, venues, gameTypes);
    }

    @Bean
    LiveMatches liveMatches(@Value("${catalog.match.url}") String matchUrl) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(MATCH_TIMEOUT);
        requests.setReadTimeout(MATCH_TIMEOUT);
        return new MatchLiveMatches(RestClient.builder().baseUrl(matchUrl).requestFactory(requests).build());
    }

    @Bean
    ManageTablesUseCase manageTables(VenueRepository venues, TableRepository tables, GameTypeRepository gameTypes,
                                     LiveMatches liveMatches, TransactionManager transactions) {
        return TransactionalUseCases.write(ManageTablesUseCase.class,
                new ManageTablesService(venues, tables, gameTypes, liveMatches, UUID::randomUUID, new SecureRandom()),
                transactions);
    }

    @Bean
    ManageGameTypesUseCase manageGameTypes(GameTypeRepository gameTypes, TableRepository tables,
                                           SensorRepository sensors, TransactionManager transactions) {
        return TransactionalUseCases.write(ManageGameTypesUseCase.class,
                new ManageGameTypesService(gameTypes, tables, sensors, UUID::randomUUID), transactions);
    }

    @Bean
    ManageOrganizationsUseCase manageOrganizations(OrganizationRepository organizations,
                                                   TransactionManager transactions) {
        return TransactionalUseCases.write(ManageOrganizationsUseCase.class,
                new ManageOrganizationsService(organizations, UUID::randomUUID), transactions);
    }

    @Bean
    ManageVenuesUseCase manageVenues(OrganizationRepository organizations, VenueRepository venues,
                                     TableRepository tables, TransactionManager transactions) {
        return TransactionalUseCases.write(ManageVenuesUseCase.class,
                new ManageVenuesService(organizations, venues, tables, UUID::randomUUID), transactions);
    }
}
