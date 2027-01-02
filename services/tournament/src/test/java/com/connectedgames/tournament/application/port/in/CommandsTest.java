package com.connectedgames.tournament.application.port.in;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.out.TournamentSearch;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class CommandsTest {

    private static final OrganizationId ORG = new OrganizationId(new UUID(1, 1));
    private static final GameTypeId GAME = new GameTypeId(new UUID(1, 2));
    private static final VenueId VENUE = new VenueId(new UUID(1, 3));
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final Page PAGE = new Page(10, 0);

    @Test
    void newRegistrationWithoutMembersHasNone() {
        assertThat(new NewRegistration("Ann", null).members()).isEmpty();
    }

    @Test
    void newRegistrationKeepsItsMembers() {
        Member ann = new Member(new PlayerId(new UUID(2, 1)), "Ann");

        assertThat(new NewRegistration("Ann", List.of(ann)).members()).containsExactly(ann);
    }

    @Test
    void newRegistrationNeedsAName() {
        assertThatNullPointerException().isThrownBy(() -> new NewRegistration(null, null))
                .withMessage("displayName");
    }

    @Test
    void newRegistrationCopiesItsMembers() {
        Member ann = new Member(new PlayerId(new UUID(2, 1)), "Ann");
        List<Member> members = new ArrayList<>(List.of(ann));

        NewRegistration registration = new NewRegistration("Ann", members);
        members.clear();

        assertThat(registration.members()).containsExactly(ann);
    }

    @Test
    void theSearchCopiesTheVenues() {
        Map<VenueId, OrganizationId> venues = new HashMap<>(Map.of(VENUE, ORG));

        TournamentSearch search = new TournamentSearch(null, null, null, null, null, venues, false, PAGE);
        venues.clear();

        assertThat(search.draftsAt()).containsExactly(Map.entry(VENUE, ORG));
    }

    @Test
    void theChangesNeedEveryPart() {
        Optional<String> none = Optional.empty();
        Change<String> keep = Change.keep();
        Change<Integer> keepNumber = Change.keep();
        Change<Instant> keepInstant = Change.keep();
        Optional<Set<VenueId>> keepVenue = Optional.empty();

        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(null, none, Optional.empty(),
                Optional.empty(), Optional.empty(), keepVenue, keep, keepNumber, keepInstant,
                keepInstant)).withMessage("gameTypeId");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), null,
                Optional.empty(), Optional.empty(), Optional.empty(), keepVenue, keep,
                keepNumber, keepInstant, keepInstant)).withMessage("name");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                null, Optional.empty(), Optional.empty(), keepVenue, keep, keepNumber,
                keepInstant, keepInstant)).withMessage("format");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), null, Optional.empty(), keepVenue, keep, keepNumber,
                keepInstant, keepInstant)).withMessage("scoring");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), Optional.empty(), null, keepVenue, keep, keepNumber,
                keepInstant, keepInstant)).withMessage("minParticipants");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), Optional.empty(), Optional.empty(), null, keep,
                keepNumber, keepInstant, keepInstant)).withMessage("venueIds");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), Optional.empty(), Optional.empty(), keepVenue, null,
                keepNumber, keepInstant, keepInstant)).withMessage("description");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), Optional.empty(), Optional.empty(), keepVenue, keep,
                null, keepInstant, keepInstant)).withMessage("maxParticipants");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), Optional.empty(), Optional.empty(), keepVenue, keep,
                keepNumber, null, keepInstant)).withMessage("startsAt");
        assertThatNullPointerException().isThrownBy(() -> new TournamentChanges(Optional.empty(), none,
                Optional.empty(), Optional.empty(), Optional.empty(), keepVenue, keep,
                keepNumber, keepInstant, null)).withMessage("registrationClosesAt");
    }

    @Test
    void noChangesKeepEverything() {
        TournamentChanges none = TournamentChanges.none();

        assertThat(none.gameTypeId()).isEmpty();
        assertThat(none.name()).isEmpty();
        assertThat(none.format()).isEmpty();
        assertThat(none.scoring()).isEmpty();
        assertThat(none.minParticipants()).isEmpty();
        assertThat(none.venueIds()).isEmpty();
        assertThat(none.description()).isInstanceOf(Change.Keep.class);
        assertThat(none.maxParticipants()).isInstanceOf(Change.Keep.class);
        assertThat(none.startsAt()).isInstanceOf(Change.Keep.class);
        assertThat(none.registrationClosesAt()).isInstanceOf(Change.Keep.class);
    }

    @Test
    void newTournamentNeedsItsRequiredParts() {
        SingleEliminationSpec format = new SingleEliminationSpec(Seeding.RANDOM, false);
        Set<VenueId> venues = Set.of(VENUE);

        assertThatNullPointerException().isThrownBy(() -> new NewTournament(null, venues, GAME, "Cup", null, format,
                ScoringPolicy.DEFAULT, 2, null, null, null)).withMessage("organizationId");
        assertThatNullPointerException().isThrownBy(() -> new NewTournament(ORG, null, GAME, "Cup", null, format,
                ScoringPolicy.DEFAULT, 2, null, null, null)).withMessage("venueIds");
        assertThatNullPointerException().isThrownBy(() -> new NewTournament(ORG, venues, null, "Cup", null, format,
                ScoringPolicy.DEFAULT, 2, null, null, null)).withMessage("gameTypeId");
        assertThatNullPointerException().isThrownBy(() -> new NewTournament(ORG, venues, GAME, "Cup", null, null,
                ScoringPolicy.DEFAULT, 2, null, null, null)).withMessage("format");
        assertThatNullPointerException().isThrownBy(() -> new NewTournament(ORG, venues, GAME, "Cup", null, format,
                null, 2, null, null, null)).withMessage("scoring");
    }

    @Test
    void theVenuesOfTheCommandsAreCopied() {
        Set<VenueId> venues = new HashSet<>(Set.of(VENUE));
        NewTournament tournament = new NewTournament(ORG, venues, GAME, "Cup", null,
                new SingleEliminationSpec(Seeding.RANDOM, false), ScoringPolicy.DEFAULT, 2, null, null, null);
        TournamentChanges changes = new TournamentChanges(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(venues), Change.keep(), Change.keep(), Change.keep(),
                Change.keep());

        venues.clear();

        assertThat(tournament.venueIds()).containsExactly(VENUE);
        assertThat(changes.venueIds()).contains(Set.of(VENUE));
    }

    @Test
    void theFiltersNeedAPage() {
        assertThatNullPointerException()
                .isThrownBy(() -> new TournamentFilter(null, null, null, null, false, null)).withMessage("page");
        assertThatNullPointerException().isThrownBy(() -> new MatchFilter(null, null, null, null, null))
                .withMessage("page");
    }

    @Test
    void theSearchNeedsItsParts() {
        assertThatNullPointerException()
                .isThrownBy(() -> new TournamentSearch(null, null, null, null, null, null, false, PAGE))
                .withMessage("draftsAt");
        assertThatNullPointerException()
                .isThrownBy(() -> new TournamentSearch(null, null, null, null, null, Map.of(), false, null))
                .withMessage("page");
    }

    @Test
    void aCompletedMatchNeedsItsIdentity() {
        MatchId matchId = new MatchId(new UUID(3, 1));

        assertThatNullPointerException().isThrownBy(
                () -> new CompletedMatch(null, null, null, null, matchId, null, false, null, null, null, 0, 0, NOW))
                .withMessage("tenantId");
        assertThatNullPointerException().isThrownBy(
                () -> new CompletedMatch(ORG, null, null, null, null, null, false, null, null, null, 0, 0, NOW))
                .withMessage("matchId");
        assertThatNullPointerException().isThrownBy(
                () -> new CompletedMatch(ORG, null, null, null, matchId, null, false, null, null, null, 0, 0, null))
                .withMessage("endedAt");
    }
}
