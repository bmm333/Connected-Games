package com.connectedgames.tournament.infrastructure;

import java.util.OptionalInt;
import java.util.UUID;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.application.AppFixtures;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.GameTypeId;

@TestConfiguration(proxyBeanMethods = false)
class StubCatalog {

    static final GameTypeId UNKNOWN = new GameTypeId(new UUID(11, 9));
    static final GameTypeId DOWN = new GameTypeId(new UUID(11, 8));

    @Bean
    @Primary
    GameTypeCatalog stubCatalog() {
        return id -> {
            if (id.equals(DOWN)) {
                throw new CatalogUnavailableException("The catalog does not answer", null);
            }
            return id.equals(UNKNOWN) ? OptionalInt.empty() : OptionalInt.of(1);
        };
    }

    @Bean
    @Primary
    VenueCatalog stubVenues() {
        return AppFixtures::ownerOf;
    }

    @Bean
    @Primary
    TableCatalog stubTables() {
        return AppFixtures::gameOf;
    }
}
