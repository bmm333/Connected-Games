package com.connectedgames.tournament.application;

import java.time.Duration;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.elimination;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static com.connectedgames.tournament.application.AppFixtures.venuesOf;

final class Harness {

    static final Duration FIVE_DAYS = Duration.ofDays(5);
    static final Duration SEVEN_DAYS = Duration.ofDays(7);

    private static final class Catalog implements GameTypeCatalog {

        private final Map<GameTypeId, Integer> games = Map.of(CHESS, 1, FOOSBALL, 2);
        private int lookups;

        @Override
        public OptionalInt participantsPerSide(GameTypeId id) {
            lookups++;
            Integer size = games.get(id);
            return size == null ? OptionalInt.empty() : OptionalInt.of(size);
        }
    }

    private static final class Venues implements VenueCatalog {

        private int lookups;

        @Override
        public Optional<OrganizationId> organizationOf(VenueId venue) {
            lookups++;
            return AppFixtures.ownerOf(venue);
        }
    }

    private static final class Tables implements TableCatalog {

        private int lookups;

        @Override
        public Optional<GameTypeId> gameTypeOf(VenueId venue, TableId table) {
            lookups++;
            return AppFixtures.gameOf(venue, table);
        }
    }

    private final Catalog catalog = new Catalog();
    private final Venues venues = new Venues();
    private final Tables tableCatalog = new Tables();
    private final AtomicLong sequence = new AtomicLong();
    private final Supplier<UUID> ids = () -> new UUID(7, sequence.incrementAndGet());

    final InMemoryTournamentRepository repository = new InMemoryTournamentRepository();
    final MutableClock clock = new MutableClock(NOW);
    final InMemoryIdempotencyRecords idempotency = new InMemoryIdempotencyRecords();
    final ManageTournamentService tournaments = tournamentsWith(new Random(7));
    final ManageRegistrationsService registrations = new ManageRegistrationsService(repository, clock, ids, idempotency);
    final RecordResultService results = new RecordResultService(repository, clock);
    final InMemoryRejectedResults rejected = new InMemoryRejectedResults();
    final ApplyMatchCompletedService completed = new ApplyMatchCompletedService(repository, rejected, clock);
    final QueryTournamentsService queries = new QueryTournamentsService(repository, rejected);
    final ChooseTablesService tables = new ChooseTablesService(repository, venues, tableCatalog);

    ManageTournamentService tournamentsWith(RandomGenerator random) {
        return new ManageTournamentService(repository, catalog, venues, clock, ids, random, idempotency);
    }

    int catalogLookups() {
        return catalog.lookups;
    }

    int venueLookups() {
        return venues.lookups;
    }

    int tableLookups() {
        return tableCatalog.lookups;
    }

    TournamentMatch onTable(TournamentMatch match) {
        Tournament tournament = repository.holding(match.id());
        return tables.putOnTable(ADMIN, tournament.id(), match.id(),
                AppFixtures.tableFor(tournament.setup().gameTypeId()));
    }

    TournamentMatch onTable(TournamentMatch match, MatchTable table) {
        return tables.putOnTable(ADMIN, repository.holding(match.id()).id(), match.id(), table);
    }

    Tournament startedOver(Set<VenueId> venueIds, int players) {
        Tournament draft = tournaments.create(ADMIN, request(ORG_A, venueIds, CHESS));
        tournaments.publish(ADMIN, draft.id());
        for (int index = 1; index <= players; index++) {
            registrations.register(playerCaller(index), draft.id(), new NewRegistration("Player " + index, null));
        }
        tournaments.start(ADMIN, draft.id());
        return reload(draft.id());
    }

    Tournament legacyStarted(int... players) {
        Tournament legacy = Tournament.draft(new TournamentId(new UUID(20, 40)), ORG_A,
                new TournamentDetails("Legacy cup", null, Set.of(), null, null, 2, null), AppFixtures.setup(CHESS),
                NOW).publish();
        Tournament started = AppFixtures.started(AppFixtures.withPlayers(legacy, players), 500);
        repository.save(started);
        return started;
    }

    NewTournament request(OrganizationId organization, GameTypeId game) {
        return request(organization, venuesOf(organization), game);
    }

    NewTournament request(OrganizationId organization, Set<VenueId> venueIds, GameTypeId game) {
        return new NewTournament(organization, venueIds, game, "Winter cup", "Fall classic",
                elimination(Seeding.MANUAL, false), ScoringPolicy.DEFAULT, 2, 16, NOW.plus(SEVEN_DAYS),
                NOW.plus(FIVE_DAYS));
    }

    Tournament draft() {
        return draft(CHESS);
    }

    Tournament draft(GameTypeId game) {
        return tournaments.create(MANAGER_A, request(ORG_A, game));
    }

    Tournament open() {
        return open(CHESS);
    }

    Tournament open(GameTypeId game) {
        Tournament draft = draft(game);
        return tournaments.publish(MANAGER_A, draft.id());
    }

    Tournament openWithPlayers(int players) {
        Tournament open = open();
        for (int index = 1; index <= players; index++) {
            registrations.register(playerCaller(index), open.id(), new NewRegistration("Player " + index, null));
        }
        return reload(open.id());
    }

    Tournament started(int players) {
        Tournament open = openWithPlayers(players);
        tournaments.start(MANAGER_A, open.id());
        return reload(open.id());
    }

    Tournament reload(TournamentId id) {
        return repository.findById(id).orElseThrow();
    }

    TournamentMatch readyMatch(Tournament tournament) {
        return tournament.bracket().matches().stream()
                .filter(match -> match.status() == TournamentMatchStatus.READY)
                .min(Comparator.comparingInt(TournamentMatch::round).thenComparingInt(TournamentMatch::slot))
                .orElseThrow();
    }

    TournamentMatch matchAt(Tournament tournament, int round, int slot) {
        return tournament.bracket().matches().stream()
                .filter(match -> match.round() == round && match.slot() == slot && !match.thirdPlace())
                .findFirst()
                .orElseThrow();
    }

    CompletedMatch completedMatch(TournamentMatch match, Side winner, int redScore, int blueScore, long matchNumber) {
        Tournament tournament = repository.holding(match.id());
        MatchTable table = tournament.bracket().find(match.id()).orElseThrow().table();
        return new CompletedMatch(ORG_A, table == null ? null : table.venueId(),
                table == null ? null : table.tableId(), tournament.setup().gameTypeId(),
                new MatchId(new UUID(30, matchNumber)), match.id(), false, winner, match.red().id(),
                match.blue().id(), redScore, blueScore, NOW.plusSeconds(600));
    }
}
