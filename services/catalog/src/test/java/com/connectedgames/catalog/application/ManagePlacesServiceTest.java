package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.NewOrganization;
import com.connectedgames.catalog.application.port.in.NewVenue;
import com.connectedgames.catalog.application.port.in.VenueChanges;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;
import com.connectedgames.catalog.domain.venue.VenueType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.connectedgames.catalog.application.CatalogFixtures.foosball;
import static com.connectedgames.catalog.application.CatalogFixtures.table;
import static com.connectedgames.catalog.application.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManagePlacesServiceTest {

    private static final UUID NEW_ID = UUID.randomUUID();

    private final InMemoryOrganizationRepository organizations = new InMemoryOrganizationRepository();
    private final InMemoryVenueRepository venues = new InMemoryVenueRepository();
    private final InMemoryTableRepository tables = new InMemoryTableRepository();
    private final ManageOrganizationsService organizationService =
            new ManageOrganizationsService(organizations, () -> NEW_ID);
    private final ManageVenuesService venueService = new ManageVenuesService(organizations, venues, tables, () -> NEW_ID);

    private final Venue belvedere = venue("Bar Belvedere", "Roma");
    private final Venue empty = venue("Circolo Aurora", "Torino");
    private final Organization group = new Organization(belvedere.organizationId(), "Gruppo Belvedere");
    private final Caller platformAdmin = new Caller(Set.of(), false, true);
    private final Caller everyOtherRole = new Caller(Set.of(belvedere.id()), true, false);

    @BeforeEach
    void setUp() {
        organizations.save(group);
        venues.add(belvedere);
        venues.add(empty);
        tables.add(table(belvedere, foosball(), "Calciobalilla verde - Tavolo 1", "belvedere-t1"));
    }

    private static VenueChanges city(String city) {
        return new VenueChanges(Optional.empty(), Optional.empty(), Optional.of(city), Optional.empty());
    }

    @Test
    void thePlatformAdminAddsAndRenamesAnOrganization() {
        Organization created = organizationService.create(platformAdmin, new NewOrganization(" Circolo Aurora APS "));

        assertThat(created.id().value()).isEqualTo(NEW_ID);
        assertThat(created.name()).isEqualTo("Circolo Aurora APS");
        assertThat(organizations.findById(created.id())).contains(created);
        assertThat(organizationService.rename(platformAdmin, group.id(), "Belvedere srl").name()).isEqualTo("Belvedere srl");
        assertThat(organizations.findById(group.id()).orElseThrow().name()).isEqualTo("Belvedere srl");
    }

    @Test
    void thePlatformAdminAddsAVenueToAnOrganization() {
        Venue created = venueService.create(platformAdmin,
                new NewVenue(group.id(), "Bar Belvedere 2", "Via Nuova 3", "Roma", VenueType.PRIVATE));

        assertThat(created.id().value()).isEqualTo(NEW_ID);
        assertThat(created.organizationId()).isEqualTo(group.id());
        assertThat(venues.findById(created.id())).contains(created);
    }

    @Test
    void aVenueOfAnOrganizationThatDoesNotExistIsABadRequest() {
        NewVenue orphan = new NewVenue(new OrganizationId(UUID.randomUUID()), "Bar", "Via Roma 1", "Roma", VenueType.PUBLIC);

        assertThatThrownBy(() -> venueService.create(platformAdmin, orphan)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void thePlatformAdminChangesAVenueButNotItsOrganization() {
        Venue changed = venueService.update(platformAdmin, belvedere.id(), city("Frascati"));

        assertThat(changed.city()).isEqualTo("Frascati");
        assertThat(changed.organizationId()).isEqualTo(belvedere.organizationId());
        assertThat(changed.name()).isEqualTo(belvedere.name());
        assertThat(venues.findById(belvedere.id())).contains(changed);
    }

    @Test
    void badTextsOrNoChangeAreABadRequest() {
        assertThatThrownBy(() -> venueService.update(platformAdmin, belvedere.id(), city(" ")))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> venueService.update(platformAdmin, belvedere.id(),
                new VenueChanges(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty())))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> organizationService.create(platformAdmin, new NewOrganization("x".repeat(81))))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void aVenueIsDeletedOnlyWithoutTables() {
        assertThatThrownBy(() -> venueService.delete(platformAdmin, belvedere.id())).isInstanceOf(ConflictException.class);

        venueService.delete(platformAdmin, empty.id());

        assertThat(venues.findById(empty.id())).isEmpty();
        assertThat(venues.findById(belvedere.id())).isPresent();
    }

    @Test
    void whatDoesNotExistIsNotFound() {
        VenueId missingVenue = new VenueId(UUID.randomUUID());

        assertThatThrownBy(() -> venueService.update(platformAdmin, missingVenue, city("Roma")))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> venueService.delete(platformAdmin, missingVenue)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> organizationService.rename(platformAdmin, new OrganizationId(UUID.randomUUID()), "X"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void onlyThePlatformAdminWritesOrganizationsAndVenues() {
        assertThatThrownBy(() -> organizationService.create(everyOtherRole, new NewOrganization("X")))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> organizationService.rename(everyOtherRole, group.id(), "X"))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> venueService.create(everyOtherRole,
                new NewVenue(group.id(), "Bar", "Via Roma 1", "Roma", VenueType.PUBLIC)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> venueService.update(everyOtherRole, belvedere.id(), city("Frascati")))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> venueService.delete(everyOtherRole, empty.id())).isInstanceOf(ForbiddenException.class);
        assertThat(venues.findById(empty.id())).isPresent();
    }
}
