package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.TournamentSearch;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.bracket.BracketKind;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.ORG_C;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.draft;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.player;
import static com.connectedgames.tournament.application.AppFixtures.roundRobin;
import static com.connectedgames.tournament.application.AppFixtures.setup;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;

public abstract class TournamentRepositoryContract {

    private static final Page ALL = new Page(100, 0);
    private static final VenueId VENUE_X = new VenueId(new UUID(12, 5));

    private TournamentRepository repository;

    public abstract TournamentRepository newRepository();

    @BeforeEach
    void createRepository() {
        repository = newRepository();
    }

    private static TournamentSearch everything(Map<VenueId, OrganizationId> draftsAt) {
        return new TournamentSearch(null, null, null, null, null, draftsAt, false, ALL);
    }

    private static TournamentSearch everything() {
        return new TournamentSearch(null, null, null, null, null, Map.of(), true, ALL);
    }

    private static Tournament withVenues(Tournament tournament, Set<VenueId> venues) {
        TournamentDetails details = tournament.details();
        return tournament.edit(new TournamentDetails(details.name(), details.description(), venues,
                details.startsAt(), details.registrationClosesAt(), details.minParticipants(),
                details.maxParticipants()));
    }

    @Test
    void aSavedTournamentCanBeFound() {
        Tournament tournament = draft(1, ORG_A, CHESS);

        repository.save(tournament);

        assertThat(repository.findById(tournament.id())).contains(tournament);
    }

    @Test
    void anUnknownTournamentIsNotFound() {
        assertThat(repository.findById(new TournamentId(new UUID(9, 9)))).isEmpty();
        assertThat(repository.findByIdForUpdate(new TournamentId(new UUID(9, 9)))).isEmpty();
    }

    @Test
    void savingAgainReplacesTheTournament() {
        Tournament draft = draft(1, ORG_A, CHESS);
        repository.save(draft);

        repository.save(draft.publish());

        assertThat(repository.findById(draft.id()).orElseThrow().status())
                .isEqualTo(TournamentStatus.REGISTRATION_OPEN);
        assertThat(repository.search(everything())).hasSize(1);
    }

    @Test
    void aTournamentComesBackWithEverythingItHad() {
        Tournament tournament = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4, 5), 100);

        repository.save(tournament);

        assertThat(repository.findById(tournament.id())).contains(tournament);
    }

    @Test
    void aSquadComesBackWithItsMembers() {
        Tournament tournament = open(1, ORG_A, FOOSBALL);
        Registration squad = new Registration(new RegistrationId(new UUID(21, 50)),
                new ParticipantId("squad-1"), "Reds",
                List.of(AppFixtures.member(1), AppFixtures.member(2)), null, NOW);
        Tournament registered = tournament.register(squad, NOW).seed(squad.id(), 3);

        repository.save(registered);

        assertThat(repository.findById(tournament.id())).contains(registered);
    }

    @Test
    void findingForUpdateGivesTheSameTournament() {
        Tournament tournament = open(1, ORG_A, CHESS);
        repository.save(tournament);

        assertThat(repository.findByIdForUpdate(tournament.id())).contains(tournament);
    }

    @Test
    void deletingRemovesTheTournament() {
        Tournament tournament = draft(1, ORG_A, CHESS);
        repository.save(tournament);

        repository.delete(tournament.id());

        assertThat(repository.findById(tournament.id())).isEmpty();
        assertThat(repository.search(everything())).isEmpty();
    }

    @Test
    void deletingAnUnknownTournamentDoesNothing() {
        Tournament tournament = draft(1, ORG_A, CHESS);
        repository.save(tournament);

        repository.delete(new TournamentId(new UUID(9, 9)));

        assertThat(repository.findById(tournament.id())).contains(tournament);
    }

    @Test
    void findsTheTournamentOfAMatch() {
        Tournament first = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        Tournament second = started(withPlayers(open(2, ORG_A, CHESS), 3, 4), 200);
        repository.save(first);
        repository.save(second);

        TournamentMatchId matchOfSecond = second.bracket().matches().get(0).id();

        assertThat(repository.findByTournamentMatchIdForUpdate(matchOfSecond)).contains(second);
    }

    @Test
    void aMatchThatDoesNotExistHasNoTournament() {
        repository.save(started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100));

        assertThat(repository.findByTournamentMatchIdForUpdate(new TournamentMatchId(new UUID(9, 9)))).isEmpty();
    }

    @Test
    void searchesByStatus() {
        repository.save(draft(1, ORG_A, CHESS));
        repository.save(open(2, ORG_A, CHESS));

        TournamentSearch search = new TournamentSearch(TournamentStatus.REGISTRATION_OPEN, null, null, null, null,
                Map.of(VENUE, ORG_A), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 2)));
    }

    @Test
    void searchesByGameType() {
        repository.save(open(1, ORG_A, CHESS));
        repository.save(open(2, ORG_A, FOOSBALL));

        TournamentSearch search = new TournamentSearch(null, FOOSBALL, null, null, null, Map.of(), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 2)));
    }

    @Test
    void searchesByVenue() {
        repository.save(withVenues(open(1, ORG_A, CHESS), Set.of(VENUE, VENUE_X)));
        repository.save(open(2, ORG_A, CHESS));

        TournamentSearch search = new TournamentSearch(null, null, VENUE_X, null, null, Map.of(), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 1)));
    }

    @Test
    void searchesByOrganization() {
        repository.save(open(1, ORG_A, CHESS));
        repository.save(open(2, ORG_B, CHESS));

        TournamentSearch search = new TournamentSearch(null, null, null, ORG_B, null, Map.of(), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 2)));
    }

    @Test
    void searchesByRegisteredPlayer() {
        repository.save(withPlayers(open(1, ORG_A, CHESS), 1, 2));
        repository.save(withPlayers(open(2, ORG_A, CHESS), 3));
        repository.save(open(3, ORG_A, CHESS));

        PlayerId two = player(2);
        TournamentSearch search = new TournamentSearch(null, null, null, null, two, Map.of(), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 1)));
    }

    @Test
    void aPlayerOfASquadIsRegistered() {
        Registration squad = new Registration(new RegistrationId(new UUID(21, 50)),
                new ParticipantId("squad-1"), "Reds",
                List.of(AppFixtures.member(7), AppFixtures.member(8)), null, NOW);
        repository.save(open(1, ORG_A, FOOSBALL).register(squad, NOW));
        repository.save(open(2, ORG_A, FOOSBALL));

        TournamentSearch search = new TournamentSearch(null, null, null, null, player(8), Map.of(), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 1)));
    }

    @Test
    void draftsAreOnlyForTheManagersOfOneOfTheirVenues() {
        repository.save(withVenues(draft(1, ORG_A, CHESS), Set.of(VENUE, VENUE_X)));
        repository.save(draft(2, ORG_B, CHESS));
        repository.save(open(3, ORG_B, CHESS));

        assertThat(repository.search(everything(Map.of()))).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 3)));
        assertThat(repository.search(everything(Map.of(VENUE_X, ORG_A)))).extracting(Tournament::id)
                .containsExactlyInAnyOrder(new TournamentId(new UUID(20, 1)), new TournamentId(new UUID(20, 3)));
        assertThat(repository.search(everything(Map.of(VENUE, ORG_A, VENUE_B, ORG_B)))).hasSize(3);
    }

    @Test
    void aDraftIsNotForTheManagerOfAVenueOfAnotherOrganization() {
        repository.save(withVenues(draft(1, ORG_A, CHESS), Set.of(VENUE_B)));
        repository.save(draft(2, ORG_B, CHESS));

        assertThat(repository.search(everything(Map.of(VENUE_B, ORG_B)))).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 2)));
        assertThat(repository.search(everything(Map.of(VENUE_B, ORG_A)))).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 1)));
    }

    @Test
    void allDraftsAreForThePlatformAdmin() {
        repository.save(draft(1, ORG_A, CHESS));
        repository.save(draft(2, ORG_C, CHESS));
        repository.save(open(3, ORG_B, CHESS));

        assertThat(repository.search(everything())).hasSize(3);
    }

    @Test
    void theVenuesAreKept() {
        Tournament tournament = withVenues(draft(1, ORG_A, CHESS), Set.of(VENUE, VENUE_X));
        repository.save(tournament);

        assertThat(repository.findById(tournament.id()).orElseThrow().details().venueIds())
                .containsExactlyInAnyOrder(VENUE, VENUE_X);

        repository.save(withVenues(tournament, Set.of(VENUE_X)));

        assertThat(repository.findById(tournament.id()).orElseThrow().details().venueIds())
                .containsExactly(VENUE_X);
    }

    @Test
    void aTournamentWithoutVenuesIsKept() {
        Tournament legacy = draft(1, ORG_C, CHESS);
        repository.save(legacy);

        assertThat(repository.findById(legacy.id())).contains(legacy);
    }

    @Test
    void theFiltersCombine() {
        repository.save(open(1, ORG_A, CHESS));
        repository.save(open(2, ORG_B, CHESS));
        repository.save(open(3, ORG_A, FOOSBALL));

        TournamentSearch search = new TournamentSearch(TournamentStatus.REGISTRATION_OPEN, CHESS, null, ORG_A,
                null, Map.of(), false, ALL);

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 1)));
    }

    @Test
    void theMostRecentComesFirst() {
        repository.save(open(1, ORG_A, CHESS, NOW));
        repository.save(open(2, ORG_A, CHESS, NOW.plus(Duration.ofHours(2))));
        repository.save(open(3, ORG_A, CHESS, NOW.plus(Duration.ofHours(1))));

        assertThat(repository.search(everything())).extracting(Tournament::id).containsExactly(
                new TournamentId(new UUID(20, 2)), new TournamentId(new UUID(20, 3)),
                new TournamentId(new UUID(20, 1)));
    }

    @Test
    void tournamentsOfTheSameInstantComeByIdentifier() {
        repository.save(draft(3, ORG_A, CHESS));
        repository.save(draft(1, ORG_A, CHESS));
        repository.save(draft(2, ORG_A, CHESS));

        assertThat(repository.search(everything()).stream().map(Tournament::id).toList()).containsExactly(
                new TournamentId(new UUID(20, 1)), new TournamentId(new UUID(20, 2)),
                new TournamentId(new UUID(20, 3)));
    }

    @Test
    void searchIsPaged() {
        for (int index = 1; index <= 5; index++) {
            repository.save(open(index, ORG_A, CHESS, NOW.plus(Duration.ofHours(index))));
        }

        TournamentSearch search = new TournamentSearch(null, null, null, null, null, Map.of(), false, new Page(2, 1));

        assertThat(repository.search(search)).extracting(Tournament::id)
                .containsExactly(new TournamentId(new UUID(20, 4)), new TournamentId(new UUID(20, 3)));
    }

    @Test
    void anUnknownGameTypeFindsNothing() {
        repository.save(open(1, ORG_A, CHESS));

        TournamentSearch search = new TournamentSearch(null, new GameTypeId(new UUID(11, 9)), null, null, null,
                Map.of(), false, ALL);

        assertThat(repository.search(search)).isEmpty();
    }

    @Test
    void aRoundRobinComesBackWithItsLegs() {
        Tournament tournament = roundRobin(1, ORG_A, CHESS, 2);

        repository.save(tournament);

        Tournament found = repository.findById(tournament.id()).orElseThrow();
        assertThat(found).isEqualTo(tournament);
        assertThat(found.setup().format()).isEqualTo(new RoundRobinSpec(2));
    }

    @Test
    void aStartedRoundRobinComesBackWithItsDraws() {
        Tournament running = started(withPlayers(roundRobin(1, ORG_A, CHESS, 2).publish(), 1, 2, 3, 4), 100);
        List<TournamentMatch> matches = running.bracket().matches();
        Tournament played = running
                .recordResult(matches.get(0).id(),
                        new Outcome(null, 2, 2, ResultSource.MANUAL, null, NOW.plusSeconds(5)), NOW.plusSeconds(5))
                .recordResult(matches.get(1).id(),
                        new Outcome(Side.BLUE, 0, 1, ResultSource.MATCH, new MatchId(new UUID(30, 1)),
                                NOW.plusSeconds(6)), NOW.plusSeconds(6));

        repository.save(played);

        Tournament found = repository.findById(played.id()).orElseThrow();
        assertThat(found).isEqualTo(played);
        assertThat(found.bracket().kind()).isEqualTo(BracketKind.ROUND_ROBIN);
        assertThat(found.bracket().matches()).hasSize(12);
        assertThat(found.bracket().matches().get(0).outcome().isDraw()).isTrue();
        assertThat(found.standings()).isEqualTo(played.standings());
    }

    @Test
    void aCompletedRoundRobinComesBack() {
        Tournament current = started(withPlayers(roundRobin(1, ORG_A, CHESS, 1).publish(), 1, 2, 3), 100);
        for (TournamentMatch match : current.bracket().matches()) {
            current = current.recordResult(match.id(),
                    new Outcome(null, 1, 1, ResultSource.MANUAL, null, NOW.plusSeconds(9)), NOW.plusSeconds(9));
        }

        repository.save(current);

        Tournament found = repository.findById(current.id()).orElseThrow();
        assertThat(found).isEqualTo(current);
        assertThat(found.status()).isEqualTo(TournamentStatus.COMPLETED);
    }

    @Test
    void aRoundRobinCanBeRewrittenAsASingleElimination() {
        Tournament draft = roundRobin(1, ORG_A, CHESS, 2);
        repository.save(draft);
        Tournament changed = draft.reconfigure(setup(CHESS));

        repository.save(changed);

        assertThat(repository.findById(draft.id())).contains(changed);
    }

    @Test
    void theTableOfAMatchAndThePlaceOfItsResultComeBack() {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4, 5, 6, 7, 8), 100);
        List<TournamentMatch> firstRound = running.bracket().matches().stream()
                .filter(match -> match.round() == 1).toList();
        MatchTable atTable = new MatchTable(VENUE, TABLE);
        MatchTable atOther = new MatchTable(VENUE, new TableId(new UUID(14, 7)));
        TournamentMatchId waiting = firstRound.get(0).id();
        TournamentMatchId fromMatch = firstRound.get(1).id();
        TournamentMatchId byHand = firstRound.get(2).id();
        TournamentMatchId nowhere = firstRound.get(3).id();
        Tournament played = running.putOnTable(waiting, atTable).putOnTable(fromMatch, atOther)
                .putOnTable(byHand, atTable)
                .recordResult(fromMatch, new Outcome(Side.BLUE, 1, 5, ResultSource.MATCH,
                        new MatchId(new UUID(30, 1)), NOW.plusSeconds(5), atOther), NOW.plusSeconds(5))
                .recordResult(byHand, new Outcome(Side.RED, 3, 0, ResultSource.MANUAL, null, NOW.plusSeconds(6),
                        atTable), NOW.plusSeconds(6))
                .recordResult(nowhere, new Outcome(Side.RED, 2, 1, ResultSource.MANUAL, null, NOW.plusSeconds(7)),
                        NOW.plusSeconds(7));

        repository.save(played);

        Tournament found = repository.findById(played.id()).orElseThrow();
        assertThat(found).isEqualTo(played);
        assertThat(found.bracket().find(waiting).orElseThrow().table()).isEqualTo(atTable);
        assertThat(found.bracket().find(waiting).orElseThrow().outcome()).isNull();
        assertThat(found.bracket().find(fromMatch).orElseThrow().table()).isEqualTo(atOther);
        assertThat(found.bracket().find(fromMatch).orElseThrow().outcome().playedAt()).isEqualTo(atOther);
        assertThat(found.bracket().find(byHand).orElseThrow().outcome().playedAt()).isEqualTo(atTable);
        assertThat(found.bracket().find(nowhere).orElseThrow().table()).isNull();
        assertThat(found.bracket().find(nowhere).orElseThrow().outcome().playedAt()).isNull();
        assertThat(repository.findByTournamentMatchIdForUpdate(waiting)).contains(played);
    }

    @Test
    void aFreedTableIsForgotten() {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4), 100);
        TournamentMatchId first = running.bracket().matches().stream()
                .filter(match -> match.round() == 1).findFirst().orElseThrow().id();
        Tournament placed = running.putOnTable(first, new MatchTable(VENUE, TABLE));
        repository.save(placed);

        repository.save(placed.freeTable(first));

        assertThat(repository.findById(running.id()).orElseThrow().bracket().find(first).orElseThrow().table())
                .isNull();
        assertThat(repository.findById(running.id())).contains(running);
    }

    @Test
    void aMovedMatchComesBackOnItsNewTable() {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3, 4), 100);
        TournamentMatchId first = running.bracket().matches().stream()
                .filter(match -> match.round() == 1).findFirst().orElseThrow().id();
        MatchTable moved = new MatchTable(VENUE, new TableId(new UUID(14, 8)));
        Tournament placed = running.putOnTable(first, new MatchTable(VENUE, TABLE));
        repository.save(placed);

        repository.save(placed.putOnTable(first, moved));

        assertThat(repository.findById(running.id()).orElseThrow().bracket().find(first).orElseThrow().table())
                .isEqualTo(moved);
    }

    @Test
    void theTablesOfARoundRobinComeBack() {
        Tournament running = started(withPlayers(roundRobin(1, ORG_A, CHESS, 1).publish(), 1, 2, 3, 4), 100);
        TournamentMatchId first = running.bracket().matches().get(0).id();
        MatchTable atTable = new MatchTable(VENUE, TABLE);
        Tournament played = running.putOnTable(first, atTable).recordResult(first,
                new Outcome(null, 2, 2, ResultSource.MATCH, new MatchId(new UUID(30, 2)), NOW.plusSeconds(5),
                        atTable), NOW.plusSeconds(5));

        repository.save(played);

        assertThat(repository.findById(played.id())).contains(played);
    }
}
