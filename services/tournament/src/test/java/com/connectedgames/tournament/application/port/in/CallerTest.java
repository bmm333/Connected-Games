package com.connectedgames.tournament.application.port.in;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class CallerTest {

    private static final OrganizationId ORG_A = new OrganizationId(new UUID(1, 1));
    private static final OrganizationId ORG_B = new OrganizationId(new UUID(1, 2));
    private static final PlayerId ANN = new PlayerId(new UUID(2, 1));
    private static final PlayerId BOB = new PlayerId(new UUID(2, 2));

    @Test
    void managesTheOrganizationsItManages() {
        Caller caller = new Caller(Set.of(ORG_A), null);

        assertThat(caller.manages(ORG_A)).isTrue();
        assertThat(caller.manages(ORG_B)).isFalse();
    }

    @Test
    void aCallerWithoutRolesManagesNothing() {
        assertThat(new Caller(Set.of(), ANN).manages(ORG_A)).isFalse();
    }

    @Test
    void aCallerCanManageManyOrganizations() {
        Caller caller = new Caller(Set.of(ORG_A, ORG_B), null);

        assertThat(caller.manages(ORG_A)).isTrue();
        assertThat(caller.manages(ORG_B)).isTrue();
    }

    @Test
    void isThePlayerOfTheToken() {
        Caller caller = new Caller(Set.of(), ANN);

        assertThat(caller.is(ANN)).isTrue();
        assertThat(caller.is(BOB)).isFalse();
    }

    @Test
    void aCallerWithoutPlayerIsNobody() {
        Caller caller = new Caller(Set.of(), null);

        assertThat(caller.is(ANN)).isFalse();
        assertThat(caller.is(null)).isFalse();
    }

    @Test
    void theOrganizationsAreCopied() {
        Set<OrganizationId> organizations = new HashSet<>(Set.of(ORG_A));
        Caller caller = new Caller(organizations, null);

        organizations.add(ORG_B);

        assertThat(caller.manages(ORG_B)).isFalse();
    }

    @Test
    void theOrganizationsAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> new Caller(null, ANN)).withMessage("managerOf");
    }
}
