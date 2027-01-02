package com.connectedgames.tournament.domain.tournament;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.domain.VenueId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class TournamentDetailsTest {

    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private static TournamentDetails named(String name) {
        return new TournamentDetails(name, null, Set.of(), null, null, 2, null);
    }

    private static TournamentDetails limits(int min, Integer max) {
        return new TournamentDetails("Cup", null, Set.of(), null, null, min, max);
    }

    private static Set<VenueId> venues(int count) {
        return IntStream.range(0, count).mapToObj(index -> new VenueId(new UUID(12, index)))
                .collect(Collectors.toSet());
    }

    @Test
    void theDetailsKeepTheirValues() {
        VenueId venue = new VenueId(UUID.randomUUID());

        TournamentDetails details = new TournamentDetails("Winter cup", "For everyone", Set.of(venue), NOW,
                NOW.minusSeconds(60), 4, 16);

        assertThat(details.name()).isEqualTo("Winter cup");
        assertThat(details.description()).isEqualTo("For everyone");
        assertThat(details.venueIds()).containsExactly(venue);
        assertThat(details.startsAt()).isEqualTo(NOW);
        assertThat(details.registrationClosesAt()).isEqualTo(NOW.minusSeconds(60));
        assertThat(details.minParticipants()).isEqualTo(4);
        assertThat(details.maxParticipants()).isEqualTo(16);
    }

    @Test
    void theOptionalFieldsCanBeMissing() {
        TournamentDetails details = new TournamentDetails("Cup", null, Set.of(), null, null, 2, null);

        assertThat(details.description()).isNull();
        assertThat(details.venueIds()).isEmpty();
        assertThat(details.startsAt()).isNull();
        assertThat(details.registrationClosesAt()).isNull();
        assertThat(details.maxParticipants()).isNull();
    }

    @Test
    void aTournamentHasAtMostTwentyVenues() {
        Set<VenueId> twenty = venues(20);

        assertThat(new TournamentDetails("Cup", null, twenty, null, null, 2, null).venueIds()).hasSize(20);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new TournamentDetails("Cup", null, venues(21), null, null, 2, null))
                .withMessageContaining("at most 20 venues");
    }

    @Test
    void theVenuesAreRequiredAndCopied() {
        Set<VenueId> venues = new HashSet<>(venues(1));
        TournamentDetails details = new TournamentDetails("Cup", null, venues, null, null, 2, null);

        venues.add(new VenueId(UUID.randomUUID()));

        assertThat(details.venueIds()).hasSize(1);
        assertThatNullPointerException()
                .isThrownBy(() -> new TournamentDetails("Cup", null, null, null, null, 2, null))
                .withMessage("venueIds");
    }

    @Test
    void theNameHasFromOneToOneHundredTwentyCharacters() {
        assertThat(named("a").name()).isEqualTo("a");
        assertThat(named("a".repeat(120)).name()).hasSize(120);
        assertThatIllegalArgumentException().isThrownBy(() -> named(""));
        assertThatIllegalArgumentException().isThrownBy(() -> named("   "));
        assertThatIllegalArgumentException().isThrownBy(() -> named("a".repeat(121)));
        assertThatNullPointerException().isThrownBy(() -> named(null));
    }

    @Test
    void theDescriptionHasAtMostTwoThousandCharacters() {
        assertThat(new TournamentDetails("Cup", "d".repeat(2000), Set.of(), null, null, 2, null).description())
                .hasSize(2000);
        assertThatIllegalArgumentException().isThrownBy(
                () -> new TournamentDetails("Cup", "d".repeat(2001), Set.of(), null, null, 2, null));
    }

    @Test
    void aTournamentNeedsAtLeastTwoParticipants() {
        assertThat(limits(2, null).minParticipants()).isEqualTo(2);
        assertThatIllegalArgumentException().isThrownBy(() -> limits(1, null)).withMessageContaining("at least 2");
        assertThatIllegalArgumentException().isThrownBy(() -> limits(0, null));
    }

    @Test
    void theMaximumCannotBeLowerThanTheMinimum() {
        assertThat(limits(4, 4).maxParticipants()).isEqualTo(4);
        assertThatIllegalArgumentException().isThrownBy(() -> limits(4, 3)).withMessageContaining("lower");
    }

    @Test
    void theMaximumIsAtMostOneHundredTwentyEight() {
        assertThat(limits(2, 128).maxParticipants()).isEqualTo(128);
        assertThatIllegalArgumentException().isThrownBy(() -> limits(2, 129)).withMessageContaining("128");
    }

    @Test
    void withoutAMaximumTheCapacityIsOneHundredTwentyEight() {
        assertThat(limits(2, null).capacity()).isEqualTo(128);
        assertThat(limits(2, 16).capacity()).isEqualTo(16);
        assertThat(TournamentDetails.MAX_PARTICIPANTS).isEqualTo(128);
    }
}
