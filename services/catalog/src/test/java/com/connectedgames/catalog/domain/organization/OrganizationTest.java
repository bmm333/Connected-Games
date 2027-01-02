package com.connectedgames.catalog.domain.organization;

import com.connectedgames.catalog.domain.OrganizationId;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class OrganizationTest {

    private final OrganizationId id = new OrganizationId(UUID.randomUUID());

    @Test
    void theNameIsStrippedShortAndPrintable() {
        assertThat(new Organization(id, " Gruppo Belvedere ").name()).isEqualTo("Gruppo Belvedere");
        assertThatIllegalArgumentException().isThrownBy(() -> new Organization(id, " "));
        assertThatIllegalArgumentException().isThrownBy(() -> new Organization(id, "x".repeat(81)));
        assertThatIllegalArgumentException().isThrownBy(() -> new Organization(id, "Gruppo\u0007"));
        assertThat(new Organization(id, "\uD83C\uDFD3".repeat(80)).name()).hasSize(160);
        assertThatIllegalArgumentException().isThrownBy(() -> new Organization(id, "\uD83C\uDFD3".repeat(81)));
    }
}
