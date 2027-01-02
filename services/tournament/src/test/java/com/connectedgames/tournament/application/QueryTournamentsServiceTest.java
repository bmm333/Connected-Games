package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.MatchFilter;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.in.TournamentFilter;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.bracket.Bracket;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.Standing;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A2;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_B;
import static com.connectedgames.tournament.application.AppFixtures.NOBODY;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.ORG_C;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.draft;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.participant;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.AppFixtures.solo;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QueryTournamentsServiceTest {

    private static final Page ALL = new Page(100, 0);
    private static final MatchTable AT_TABLE = new MatchTable(VENUE, TABLE);
    private static final MatchTable AT_A2 = new MatchTable(VENUE_A2, TABLE_A2);

    private final Harness world = new Harness();

    private static TournamentId id(int index) {
        return new TournamentId(new UUID(20, index));
    }

    private static TournamentFilter everything() {
        return new TournamentFilter(null, null, null, null, false, ALL);
    }

    private static MatchId matchId(long number) {
        return new MatchId(new UUID(30, number));
    }

    private static MatchFilter allMatches() {
        return new MatchFilter(null, null, null, null, ALL);
    }

    private List<TournamentId> listed(Caller caller, TournamentFilter filter) {
        return world.queries.list(caller, filter).stream().map(Tournament::id).toList();
    }

    @Test
    void aTournamentThatIsNotADraftIsVisibleToEveryone() {
        Tournament open = world.open();

        assertThat(world.queries.get(playerCaller(1), open.id())).isEqualTo(open);
        assertThat(world.queries.get(MANAGER_B, open.id())).isEqualTo(open);
        assertThat(world.queries.get(NOBODY, open.id())).isEqualTo(open);
    }

    @Test
    void aManagerSeesTheDraftOfItsOrganization() {
        Tournament draft = world.draft();

        assertThat(world.queries.get(MANAGER_A, draft.id())).isEqualTo(draft);
    }

    @Test
    void aDraftOfAnotherOrganizationDoesNotExist() {
        Tournament draft = world.draft();

        assertThatThrownBy(() -> world.queries.get(MANAGER_B, draft.id()))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.queries.get(playerCaller(1), draft.id()))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.queries.get(NOBODY, draft.id()))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void aTournamentThatDoesNotExistIsNotFound() {
        assertThatThrownBy(() -> world.queries.get(MANAGER_A, new TournamentId(new UUID(9, 9))))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void theListShowsOnlyWhatTheCallerCanSee() {
        world.repository.save(draft(1, ORG_A, CHESS, NOW.plusSeconds(1)));
        world.repository.save(draft(2, ORG_B, CHESS, NOW.plusSeconds(2)));
        world.repository.save(open(3, ORG_B, CHESS, NOW.plusSeconds(3)));

        assertThat(listed(MANAGER_A, everything())).containsExactly(id(3), id(1));
        assertThat(listed(MANAGER_B, everything())).containsExactly(id(3), id(2));
        assertThat(listed(playerCaller(1), everything())).containsExactly(id(3));
        assertThat(listed(NOBODY, everything())).containsExactly(id(3));
    }

    @Test
    void aManagerOfSeveralOrganizationsSeesTheDraftsOfAll() {
        world.repository.save(draft(1, ORG_A, CHESS, NOW.plusSeconds(1)));
        world.repository.save(draft(2, ORG_B, CHESS, NOW.plusSeconds(2)));

        assertThat(listed(new Caller(Map.of(VENUE, ORG_A, VENUE_B, ORG_B), false, null), everything()))
                .containsExactly(id(2), id(1));
    }

    @Test
    void thePlatformAdminSeesEveryDraft() {
        world.repository.save(draft(1, ORG_A, CHESS, NOW.plusSeconds(1)));
        world.repository.save(draft(2, ORG_C, CHESS, NOW.plusSeconds(2)));

        assertThat(listed(ADMIN, everything())).containsExactly(id(2), id(1));
        assertThat(world.queries.get(ADMIN, id(2))).isNotNull();
    }

    @Test
    void aManagerOfOneVenueOfTheTournamentSeesItsDraft() {
        Caller second = new Caller(Map.of(VENUE_A2, ORG_A), false, null);
        Tournament draft = draft(1, ORG_A, CHESS);
        TournamentDetails details = draft.details();
        world.repository.save(draft.edit(new TournamentDetails(details.name(), null, Set.of(VENUE, VENUE_A2), null,
                null, 2, null)));

        assertThat(listed(second, everything())).containsExactly(id(1));
        assertThat(world.queries.get(second, id(1)).id()).isEqualTo(id(1));
    }

    @Test
    void theListIsFilteredByStatus() {
        world.repository.save(draft(1, ORG_A, CHESS));
        world.repository.save(open(2, ORG_A, CHESS));

        assertThat(listed(MANAGER_A, new TournamentFilter(TournamentStatus.DRAFT, null, null, null, false, ALL)))
                .containsExactly(id(1));
    }

    @Test
    void theListIsFilteredByGame() {
        world.repository.save(open(1, ORG_A, CHESS));
        world.repository.save(open(2, ORG_A, FOOSBALL));

        assertThat(listed(MANAGER_A, new TournamentFilter(null, FOOSBALL, null, null, false, ALL)))
                .containsExactly(id(2));
    }

    @Test
    void theListIsFilteredByVenue() {
        VenueId venue = new VenueId(new UUID(12, 7));
        Tournament open = open(1, ORG_A, CHESS);
        TournamentDetails details = open.details();
        world.repository.save(open.edit(new TournamentDetails(details.name(), null, Set.of(VENUE, venue), null,
                null, 2, null)));
        world.repository.save(open(2, ORG_A, CHESS));

        assertThat(listed(MANAGER_A, new TournamentFilter(null, null, venue, null, false, ALL)))
                .containsExactly(id(1));
    }

    @Test
    void theListIsFilteredByOrganization() {
        world.repository.save(open(1, ORG_A, CHESS));
        world.repository.save(open(2, ORG_B, CHESS));

        assertThat(listed(MANAGER_A, new TournamentFilter(null, null, null, ORG_B, false, ALL)))
                .containsExactly(id(2));
    }

    @Test
    void mineListsTheTournamentsWhereThePlayerIsRegistered() {
        world.repository.save(withPlayers(open(1, ORG_A, CHESS, NOW.plusSeconds(1)), 1, 2));
        world.repository.save(withPlayers(open(2, ORG_A, CHESS, NOW.plusSeconds(2)), 3));
        world.repository.save(withPlayers(open(3, ORG_B, CHESS, NOW.plusSeconds(3)), 1));

        assertThat(listed(playerCaller(1), new TournamentFilter(null, null, null, null, true, ALL)))
                .containsExactly(id(3), id(1));
        assertThat(listed(playerCaller(1), everything())).containsExactly(id(3), id(2), id(1));
    }

    @Test
    void mineWithoutAPlayerIsEmpty() {
        world.repository.save(withPlayers(open(1, ORG_A, CHESS), 1));

        assertThat(listed(NOBODY, new TournamentFilter(null, null, null, null, true, ALL))).isEmpty();
        assertThat(listed(MANAGER_A, new TournamentFilter(null, null, null, null, true, ALL))).isEmpty();
    }

    @Test
    void aPlayerOfASquadFindsItsTournament() {
        Tournament open = world.open(FOOSBALL);
        world.registrations.register(MANAGER_A, open.id(), new NewRegistration("Reds", List.of(AppFixtures.member(1), AppFixtures.member(2))));

        assertThat(listed(playerCaller(2), new TournamentFilter(null, null, null, null, true, ALL)))
                .containsExactly(open.id());
    }

    @Test
    void theListIsPaged() {
        for (int index = 1; index <= 5; index++) {
            world.repository.save(open(index, ORG_A, CHESS, NOW.plus(Duration.ofHours(index))));
        }

        assertThat(listed(MANAGER_A, new TournamentFilter(null, null, null, null, false, new Page(2, 1))))
                .containsExactly(id(4), id(3));
    }

    @Test
    void theRegistrationsComeInTheOrderTheyArrived() {
        Tournament tournament = withPlayers(open(1, ORG_A, CHESS), 1, 2, 3);
        world.repository.save(new Tournament(tournament.id(), tournament.organizationId(), tournament.details(),
                tournament.setup(), tournament.status(), List.of(solo(3), solo(1), solo(2)), null,
                tournament.createdAt(), null, null));

        assertThat(world.queries.registrations(playerCaller(9), id(1), ALL)).containsExactly(solo(1), solo(2),
                solo(3));
    }

    @Test
    void theRegistrationsArePaged() {
        world.repository.save(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4));

        assertThat(world.queries.registrations(playerCaller(9), id(1), new Page(2, 1))).containsExactly(solo(2),
                solo(3));
    }

    @Test
    void theRegistrationsOfADraftAreOnlyForItsManagers() {
        world.repository.save(draft(1, ORG_A, CHESS));

        assertThat(world.queries.registrations(MANAGER_A, id(1), ALL)).isEmpty();
        assertThatThrownBy(() -> world.queries.registrations(playerCaller(1), id(1), ALL))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void thereAreNoMatchesBeforeTheStart() {
        Tournament open = world.openWithPlayers(2);

        assertThat(world.queries.matches(playerCaller(1), open.id(), allMatches())).isEmpty();
    }

    @Test
    void theMatchesComeByRoundAndSlot() {
        Tournament started = world.started(8);

        List<TournamentMatch> matches = world.queries.matches(playerCaller(1), started.id(), allMatches());

        assertThat(matches).hasSize(7);
        assertThat(matches).extracting(match -> match.round() * 10 + match.slot())
                .containsExactly(10, 11, 12, 13, 20, 21, 30);
    }

    @Test
    void theMatchesComeByRoundAndSlotWhateverTheStoredOrder() {
        Tournament started = world.started(8);
        List<TournamentMatch> reversed = new ArrayList<>(started.bracket().matches());
        Collections.reverse(reversed);
        world.repository.save(new Tournament(started.id(), started.organizationId(), started.details(),
                started.setup(), started.status(), started.registrations(), new Bracket(reversed),
                started.createdAt(), started.startedAt(), started.completedAt()));

        assertThat(world.queries.matches(playerCaller(1), started.id(), allMatches()))
                .extracting(match -> match.round() * 10 + match.slot())
                .containsExactly(10, 11, 12, 13, 20, 21, 30);
    }

    @Test
    void theMatchesAreFilteredByRound() {
        Tournament started = world.started(8);

        assertThat(world.queries.matches(playerCaller(1), started.id(), new MatchFilter(2, null, null, null, ALL)))
                .extracting(TournamentMatch::round).containsExactly(2, 2);
    }

    @Test
    void theMatchesAreFilteredByStatus() {
        Tournament started = world.started(8);

        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, TournamentMatchStatus.READY, null, null, ALL))).hasSize(4);
        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, TournamentMatchStatus.PENDING, null, null, ALL))).hasSize(3);
        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, TournamentMatchStatus.COMPLETED, null, null, ALL))).isEmpty();
    }

    @Test
    void theMatchesAreFilteredByParticipant() {
        Tournament started = world.started(8);

        List<TournamentMatch> matches = world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, null, participant(3), null, ALL));

        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).red().id().equals(participant(3)) || matches.get(0).blue().id()
                .equals(participant(3))).isTrue();
    }

    @Test
    void aParticipantIsFoundOnEitherSide() {
        Tournament started = world.started(8);
        TournamentMatch first = world.matchAt(started, 1, 0);

        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, null, first.red().id(), null, ALL))).extracting(TournamentMatch::id)
                .containsExactly(first.id());
        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, null, first.blue().id(), null, ALL))).extracting(TournamentMatch::id)
                .containsExactly(first.id());
    }

    @Test
    void aParticipantAlsoFindsTheMatchesItHasWon() {
        Tournament started = world.started(8);
        TournamentMatch first = world.matchAt(started, 1, 0);
        world.results.record(MANAGER_A, started.id(), first.id(), new ManualResult(Side.RED, 3, 1));

        List<TournamentMatch> matches = world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, null, first.red().id(), null, ALL));

        assertThat(matches).extracting(TournamentMatch::round).containsExactly(1, 2);
    }

    @Test
    void theFiltersOfTheMatchesCombine() {
        Tournament started = world.started(8);

        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(1, TournamentMatchStatus.READY, participant(1), null, ALL))).hasSize(1);
        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(2, TournamentMatchStatus.READY, null, null, ALL))).isEmpty();
    }

    @Test
    void theMatchesArePaged() {
        Tournament started = world.started(8);

        assertThat(world.queries.matches(playerCaller(1), started.id(), new MatchFilter(null, null, null,
                null, new Page(3, 2)))).extracting(match -> match.round() * 10 + match.slot())
                .containsExactly(12, 13, 20);
    }

    @Test
    void aSingleMatchIsFound() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.readyMatch(started);

        assertThat(world.queries.match(playerCaller(1), started.id(), ready.id())).isEqualTo(ready);
    }

    @Test
    void aMatchThatDoesNotExistIsNotFound() {
        Tournament started = world.started(4);

        assertThatThrownBy(() -> world.queries.match(playerCaller(1), started.id(),
                new TournamentMatchId(new UUID(9, 9)))).isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void thereIsNoMatchBeforeTheStart() {
        Tournament open = world.openWithPlayers(2);

        assertThatThrownBy(() -> world.queries.match(playerCaller(1), open.id(),
                new TournamentMatchId(new UUID(9, 9)))).isInstanceOf(UnknownTournamentMatchException.class);
    }

    @Test
    void thereAreNoStandingsBeforeTheStart() {
        Tournament open = world.openWithPlayers(2);

        assertThat(world.queries.standings(playerCaller(1), open.id())).isEmpty();
    }

    @Test
    void theStandingsFollowTheResults() {
        Tournament started = world.started(2);
        TournamentMatch ready = world.readyMatch(started);
        world.results.record(MANAGER_A, started.id(), ready.id(), new ManualResult(Side.BLUE, 1, 3));

        List<Standing> standings = world.queries.standings(playerCaller(1), started.id());

        assertThat(standings).extracting(standing -> standing.entrant().id())
                .containsExactly(ready.blue().id(), ready.red().id());
        assertThat(standings).extracting(Standing::rank).containsExactly(1, 2);
    }

    @Test
    void theStandingsOfADraftAreOnlyForItsManagers() {
        world.repository.save(draft(1, ORG_A, CHESS));

        assertThat(world.queries.standings(MANAGER_A, id(1))).isEmpty();
        assertThatThrownBy(() -> world.queries.standings(playerCaller(1), id(1)))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void theMatchesOfAnUnknownTournamentAreNotFound() {
        assertThatThrownBy(() -> world.queries.matches(MANAGER_A, new TournamentId(new UUID(9, 9)), allMatches()))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.queries.match(MANAGER_A, new TournamentId(new UUID(9, 9)),
                new TournamentMatchId(new UUID(9, 8)))).isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.queries.registrations(MANAGER_A, new TournamentId(new UUID(9, 9)), ALL))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.queries.standings(MANAGER_A, new TournamentId(new UUID(9, 9))))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void theRegistrationsAreVisibleToEveryPlayer() {
        world.repository.save(withPlayers(open(1, ORG_A, CHESS), 1));

        assertThat(world.queries.registrations(playerCaller(2), id(1), ALL)).extracting(Registration::participantId)
                .containsExactly(participant(1));
    }

    @Test
    void theMatchesAreFilteredByTheVenueOfTheirTable() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 8);
        TournamentMatch first = world.onTable(world.matchAt(started, 1, 0), AT_TABLE);
        TournamentMatch second = world.onTable(world.matchAt(started, 1, 1), AT_A2);
        TournamentMatch third = world.onTable(world.matchAt(started, 1, 2), AT_A2);

        assertThat(world.queries.matches(playerCaller(1), started.id(), new MatchFilter(null, null, null, VENUE_A2,
                ALL))).extracting(TournamentMatch::id).containsExactly(second.id(), third.id());
        assertThat(world.queries.matches(playerCaller(1), started.id(), new MatchFilter(null, null, null, VENUE,
                ALL))).extracting(TournamentMatch::id).containsExactly(first.id());
        assertThat(world.queries.matches(playerCaller(1), started.id(), new MatchFilter(null, null, null, VENUE_B,
                ALL))).isEmpty();
    }

    @Test
    void theVenueFilterCombinesWithTheOthersAndKeepsThePlayedMatches() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 8);
        TournamentMatch played = world.onTable(world.matchAt(started, 1, 1), AT_A2);
        TournamentMatch waiting = world.onTable(world.matchAt(started, 1, 2), AT_A2);
        world.results.record(ADMIN, started.id(), played.id(), new ManualResult(Side.RED, 3, 1));

        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, TournamentMatchStatus.READY, null, VENUE_A2, ALL)))
                .extracting(TournamentMatch::id).containsExactly(waiting.id());
        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(null, TournamentMatchStatus.COMPLETED, null, VENUE_A2, ALL)))
                .extracting(TournamentMatch::id).containsExactly(played.id());
        assertThat(world.queries.matches(playerCaller(1), started.id(),
                new MatchFilter(2, null, null, VENUE_A2, ALL))).isEmpty();
    }

    @Test
    void aMatchKnowsItsTable() {
        Tournament started = world.started(4);
        TournamentMatch ready = world.onTable(world.readyMatch(started));

        assertThat(world.queries.match(playerCaller(1), started.id(), ready.id()).table()).isEqualTo(AT_TABLE);
    }

    @Test
    void aManagerOfOneVenueOfTheTournamentReadsItsRejectedResults() {
        Tournament started = world.startedOver(Set.of(VENUE, VENUE_A2), 4);
        CompletedMatch event = world.completedMatch(world.readyMatch(started), Side.RED, 5, 2, 1);
        world.completed.apply(event);

        List<RejectedResult> results = world.queries.rejectedResults(MANAGER_A2, started.id(), ALL);

        assertThat(results).extracting(RejectedResult::matchId).containsExactly(event.matchId());
        assertThat(results.get(0).reason()).isEqualTo(RejectionReason.NOT_ON_A_TABLE);
        assertThat(world.queries.rejectedResults(MANAGER_A, started.id(), ALL)).isEqualTo(results);
    }

    @Test
    void thePlatformAdminReadsTheRejectedResults() {
        Tournament started = world.started(4);
        world.completed.apply(world.completedMatch(world.readyMatch(started), Side.RED, 5, 2, 1));

        assertThat(world.queries.rejectedResults(ADMIN, started.id(), ALL)).hasSize(1);
    }

    @Test
    void onlyTheManagersOfTheTournamentReadTheRejectedResults() {
        Tournament started = world.started(4);
        world.completed.apply(world.completedMatch(world.readyMatch(started), Side.RED, 5, 2, 1));

        assertThatThrownBy(() -> world.queries.rejectedResults(playerCaller(1), started.id(), ALL))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.queries.rejectedResults(NOBODY, started.id(), ALL))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.queries.rejectedResults(MANAGER_B, started.id(), ALL))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> world.queries.rejectedResults(MANAGER_A2, started.id(), ALL))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void theRejectedResultsOfADraftAreOnlyForItsManagers() {
        Tournament draft = world.draft();

        assertThat(world.queries.rejectedResults(MANAGER_A, draft.id(), ALL)).isEmpty();
        assertThatThrownBy(() -> world.queries.rejectedResults(MANAGER_B, draft.id(), ALL))
                .isInstanceOf(TournamentNotFoundException.class);
        assertThatThrownBy(() -> world.queries.rejectedResults(playerCaller(1), draft.id(), ALL))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void theRejectedResultsOfAnUnknownTournamentAreNotFound() {
        assertThatThrownBy(() -> world.queries.rejectedResults(ADMIN, new TournamentId(new UUID(9, 9)), ALL))
                .isInstanceOf(TournamentNotFoundException.class);
    }

    @Test
    void theRejectedResultsOfATournamentWithoutVenuesAreForThePlatformAdmin() {
        Tournament legacy = world.legacyStarted(1, 2, 3, 4);
        world.completed.apply(world.completedMatch(world.readyMatch(legacy), Side.RED, 5, 2, 1));

        assertThat(world.queries.rejectedResults(ADMIN, legacy.id(), ALL)).hasSize(1);
        assertThatThrownBy(() -> world.queries.rejectedResults(MANAGER_A, legacy.id(), ALL))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void theRejectedResultsComeMostRecentFirstAndArePaged() {
        Tournament started = world.started(8);
        for (int slot = 0; slot < 4; slot++) {
            world.completed.apply(world.completedMatch(world.matchAt(started, 1, slot), Side.RED, 5, 2, slot + 1));
            world.clock.advance(Duration.ofMinutes(1));
        }

        assertThat(world.queries.rejectedResults(MANAGER_A, started.id(), ALL)).extracting(RejectedResult::matchId)
                .containsExactly(matchId(4), matchId(3), matchId(2), matchId(1));
        assertThat(world.queries.rejectedResults(MANAGER_A, started.id(), new Page(2, 1)))
                .extracting(RejectedResult::matchId).containsExactly(matchId(3), matchId(2));
        assertThat(world.queries.rejectedResults(MANAGER_A, started.id(), new Page(2, 4))).isEmpty();
    }

    @Test
    void rejectedResultsOfTheSameInstantComeByMatch() {
        Tournament started = world.started(8);
        world.completed.apply(world.completedMatch(world.matchAt(started, 1, 0), Side.RED, 5, 2, 3));
        world.completed.apply(world.completedMatch(world.matchAt(started, 1, 1), Side.RED, 5, 2, 1));
        world.completed.apply(world.completedMatch(world.matchAt(started, 1, 2), Side.RED, 5, 2, 2));

        assertThat(world.queries.rejectedResults(MANAGER_A, started.id(), ALL)).extracting(RejectedResult::matchId)
                .containsExactly(matchId(1), matchId(2), matchId(3));
    }

    @Test
    void theRejectedResultsOfAnotherTournamentAreNotListed() {
        Tournament first = world.started(2);
        Tournament second = world.started(2);
        world.completed.apply(world.completedMatch(world.readyMatch(first), Side.RED, 5, 2, 1));

        assertThat(world.queries.rejectedResults(MANAGER_A, first.id(), ALL)).hasSize(1);
        assertThat(world.queries.rejectedResults(MANAGER_A, second.id(), ALL)).isEmpty();
    }
}
