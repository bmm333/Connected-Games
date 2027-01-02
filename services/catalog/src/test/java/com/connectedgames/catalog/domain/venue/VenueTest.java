package com.connectedgames.catalog.domain.venue;

import com.connectedgames.catalog.domain.OrganizationId;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class VenueTest {

    private static Venue venue(String name, String address, String city) {
        return new Venue(new VenueId(UUID.randomUUID()), new OrganizationId(UUID.randomUUID()), name, address, city,
                VenueType.PUBLIC);
    }

    @Test
    void stripsItsTexts() {
        Venue venue = venue(" Bar Belvedere ", " Via del Belvedere 12 ", " Roma ");

        assertThat(venue.name()).isEqualTo("Bar Belvedere");
        assertThat(venue.address()).isEqualTo("Via del Belvedere 12");
        assertThat(venue.city()).isEqualTo("Roma");
    }

    @Test
    void theAddressIsMandatoryLikeTheNameAndTheCity() {
        assertThatIllegalArgumentException().isThrownBy(() -> venue("Bar", null, "Roma"));
        assertThatIllegalArgumentException().isThrownBy(() -> venue(" ", "Via Roma 1", "Roma"));
        assertThatIllegalArgumentException().isThrownBy(() -> venue("Bar", "Via Roma 1", ""));
    }

    @Test
    void textsHaveALimit() {
        assertThatIllegalArgumentException().isThrownBy(() -> venue("x".repeat(81), "Via Roma 1", "Roma"));
        assertThatIllegalArgumentException().isThrownBy(() -> venue("Bar", "x".repeat(121), "Roma"));
        assertThatIllegalArgumentException().isThrownBy(() -> venue("Bar", "Via Roma 1", "x".repeat(61)));
        assertThatIllegalArgumentException().isThrownBy(() -> venue("Bar\u0007", "Via Roma 1", "Roma"));
    }
}
