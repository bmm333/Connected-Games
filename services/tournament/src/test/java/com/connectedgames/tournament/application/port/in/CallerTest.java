package com.connectedgames.tournament.application.port.in;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class CallerTest {

    private static final OrganizationId GROUP = new OrganizationId(new UUID(10, 1));
    private static final OrganizationId CLUB = new OrganizationId(new UUID(10, 2));
    private static final VenueId BAR = new VenueId(new UUID(1, 1));
    private static final VenueId PUB = new VenueId(new UUID(1, 2));
    private static final PlayerId ANN = new PlayerId(new UUID(2, 1));
    private static final PlayerId BOB = new PlayerId(new UUID(2, 2));

    @Test
    void managesTheVenuesItManages() {
        Caller caller = new Caller(Map.of(BAR, GROUP), false, null);

        assertThat(caller.manages(GROUP, BAR)).isTrue();
        assertThat(caller.manages(GROUP, PUB)).isFalse();
    }

    @Test
    void aVenueCountsOnlyForTheOrganizationOfTheRole() {
        Caller caller = new Caller(Map.of(BAR, GROUP), false, null);

        assertThat(caller.manages(CLUB, BAR)).isFalse();
        assertThat(caller.managesAll(CLUB, Set.of(BAR))).isFalse();
        assertThat(caller.managesAny(CLUB, Set.of(BAR))).isFalse();
    }

    @Test
    void aCallerWithoutRolesManagesNothing() {
        Caller caller = new Caller(Map.of(), false, ANN);

        assertThat(caller.manages(GROUP, BAR)).isFalse();
        assertThat(caller.managesAll(GROUP, Set.of(BAR))).isFalse();
        assertThat(caller.managesAny(GROUP, Set.of(BAR))).isFalse();
    }

    @Test
    void managesAllOnlyWhenItManagesEveryVenue() {
        Caller caller = new Caller(Map.of(BAR, GROUP), false, null);

        assertThat(caller.managesAll(GROUP, Set.of(BAR))).isTrue();
        assertThat(caller.managesAll(GROUP, Set.of(BAR, PUB))).isFalse();
        assertThat(new Caller(Map.of(BAR, GROUP, PUB, GROUP), false, null).managesAll(GROUP, Set.of(BAR, PUB)))
                .isTrue();
    }

    @Test
    void managesAnyWhenItManagesOneOfTheVenues() {
        Caller caller = new Caller(Map.of(BAR, GROUP), false, null);

        assertThat(caller.managesAny(GROUP, Set.of(BAR, PUB))).isTrue();
        assertThat(caller.managesAny(GROUP, Set.of(PUB))).isFalse();
    }

    @Test
    void nobodyButThePlatformAdminManagesNoVenues() {
        assertThat(new Caller(Map.of(BAR, GROUP), false, null).managesAll(GROUP, Set.of())).isFalse();
        assertThat(new Caller(Map.of(BAR, GROUP), false, null).managesAny(GROUP, Set.of())).isFalse();
        assertThat(new Caller(Map.of(), true, null).managesAll(GROUP, Set.of())).isTrue();
        assertThat(new Caller(Map.of(), true, null).managesAny(GROUP, Set.of())).isTrue();
    }

    @Test
    void thePlatformAdminManagesEveryVenue() {
        Caller admin = new Caller(Map.of(), true, null);

        assertThat(admin.manages(CLUB, BAR)).isTrue();
        assertThat(admin.managesAll(GROUP, Set.of(BAR, PUB))).isTrue();
        assertThat(admin.managesAny(GROUP, Set.of(PUB))).isTrue();
    }

    @Test
    void isThePlayerOfTheToken() {
        Caller caller = new Caller(Map.of(), false, ANN);

        assertThat(caller.is(ANN)).isTrue();
        assertThat(caller.is(BOB)).isFalse();
    }

    @Test
    void aCallerWithoutPlayerIsNobody() {
        Caller caller = new Caller(Map.of(), false, null);

        assertThat(caller.is(ANN)).isFalse();
        assertThat(caller.is(null)).isFalse();
    }

    @Test
    void theVenuesAreCopied() {
        Map<VenueId, OrganizationId> venues = new HashMap<>(Map.of(BAR, GROUP));
        Caller caller = new Caller(venues, false, null);

        venues.put(PUB, GROUP);

        assertThat(caller.manages(GROUP, PUB)).isFalse();
    }

    @Test
    void theVenuesAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> new Caller(null, false, ANN)).withMessage("managedVenues");
    }
}
