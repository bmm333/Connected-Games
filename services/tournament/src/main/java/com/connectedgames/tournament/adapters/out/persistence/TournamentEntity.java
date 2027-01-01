package com.connectedgames.tournament.adapters.out.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.hibernate.annotations.BatchSize;

import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.bracket.Bracket;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.FormatSpec;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentSetup;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "tournament")
class TournamentEntity {

    private static final String SINGLE_ELIMINATION = "SINGLE_ELIMINATION";
    private static final String ROUND_ROBIN = "ROUND_ROBIN";

    @Id
    private UUID id;
    private UUID organizationId;
    private UUID gameTypeId;
    private int squadSize;
    private String name;
    private String description;
    @Enumerated(EnumType.STRING)
    private TournamentStatus status;
    private String format;
    @Enumerated(EnumType.STRING)
    private Seeding seeding;
    private boolean thirdPlaceMatch;
    private Integer legs;
    private BigDecimal pointsWin;
    private BigDecimal pointsDraw;
    private BigDecimal pointsLoss;
    private int minParticipants;
    private Integer maxParticipants;
    private Instant startsAt;
    private Instant registrationClosesAt;
    private Instant createdAt;
    private Instant startedAt;
    private Instant completedAt;

    @ElementCollection
    @CollectionTable(name = "tournament_tiebreaker", joinColumns = @JoinColumn(name = "tournament_id"))
    @OrderColumn(name = "position")
    @Column(name = "tiebreaker")
    @Enumerated(EnumType.STRING)
    @BatchSize(size = 64)
    private List<Tiebreaker> tiebreakers = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "tournament_venue", joinColumns = @JoinColumn(name = "tournament_id"))
    @Column(name = "venue_id")
    @BatchSize(size = 64)
    private Set<UUID> venueIds = new HashSet<>();

    @OneToMany(mappedBy = "tournament", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    @BatchSize(size = 64)
    private List<RegistrationEntity> registrations = new ArrayList<>();

    @OneToMany(mappedBy = "tournament", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    @BatchSize(size = 64)
    private List<TournamentMatchEntity> matches = new ArrayList<>();

    protected TournamentEntity() {
    }

    UUID id() {
        return id;
    }

    void apply(Tournament tournament) {
        TournamentDetails details = tournament.details();
        TournamentSetup setup = tournament.setup();
        ScoringPolicy scoring = setup.scoring();
        id = tournament.id().value();
        organizationId = tournament.organizationId().value();
        gameTypeId = setup.gameTypeId().value();
        squadSize = setup.squadSize();
        name = details.name();
        description = details.description();
        status = tournament.status();
        switch (setup.format()) {
            case SingleEliminationSpec spec -> {
                format = SINGLE_ELIMINATION;
                seeding = spec.seeding();
                thirdPlaceMatch = spec.thirdPlaceMatch();
                legs = null;
            }
            case RoundRobinSpec spec -> {
                format = ROUND_ROBIN;
                seeding = spec.seeding();
                thirdPlaceMatch = false;
                legs = spec.legs();
            }
        }
        pointsWin = scoring.win();
        pointsDraw = scoring.draw();
        pointsLoss = scoring.loss();
        minParticipants = details.minParticipants();
        maxParticipants = details.maxParticipants();
        startsAt = details.startsAt();
        registrationClosesAt = details.registrationClosesAt();
        createdAt = tournament.createdAt();
        startedAt = tournament.startedAt();
        completedAt = tournament.completedAt();
        if (!tiebreakers.equals(scoring.tiebreakers())) {
            tiebreakers.clear();
            tiebreakers.addAll(scoring.tiebreakers());
        }
        Set<UUID> venues = details.venueIds().stream().map(VenueId::value).collect(Collectors.toSet());
        if (!venueIds.equals(venues)) {
            venueIds.clear();
            venueIds.addAll(venues);
        }
        syncRegistrations(tournament.registrations());
        syncMatches(tournament.bracket() == null ? List.of() : tournament.bracket().matches());
    }

    private void syncRegistrations(List<Registration> domain) {
        Map<UUID, RegistrationEntity> existing = new HashMap<>();
        registrations.forEach(row -> existing.put(row.id(), row));
        List<RegistrationEntity> ordered = new ArrayList<>();
        for (int index = 0; index < domain.size(); index++) {
            Registration registration = domain.get(index);
            RegistrationEntity row = existing.get(registration.id().value());
            if (row == null) {
                row = RegistrationEntity.create(this, registration.id().value());
            }
            row.update(index, registration);
            ordered.add(row);
        }
        if (!registrations.equals(ordered)) {
            registrations.clear();
            registrations.addAll(ordered);
        }
    }

    private void syncMatches(List<TournamentMatch> domain) {
        Map<UUID, TournamentMatchEntity> existing = new HashMap<>();
        matches.forEach(row -> existing.put(row.id(), row));
        List<TournamentMatchEntity> ordered = new ArrayList<>();
        for (int index = 0; index < domain.size(); index++) {
            TournamentMatch match = domain.get(index);
            TournamentMatchEntity row = existing.get(match.id().value());
            if (row == null) {
                row = TournamentMatchEntity.create(this, match.id().value());
            }
            row.update(index, match);
            ordered.add(row);
        }
        if (!matches.equals(ordered)) {
            matches.clear();
            matches.addAll(ordered);
        }
    }

    Tournament toDomain() {
        FormatSpec spec = switch (format) {
            case SINGLE_ELIMINATION -> new SingleEliminationSpec(seeding, thirdPlaceMatch);
            case ROUND_ROBIN -> new RoundRobinSpec(legs);
            default -> throw new IllegalStateException("Unknown format " + format);
        };
        ScoringPolicy scoring = new ScoringPolicy(pointsWin, pointsDraw, pointsLoss, List.copyOf(tiebreakers));
        TournamentDetails details = new TournamentDetails(name, description,
                venueIds.stream().map(VenueId::new).collect(Collectors.toSet()), startsAt, registrationClosesAt,
                minParticipants, maxParticipants);
        TournamentSetup setup = new TournamentSetup(new GameTypeId(gameTypeId), squadSize, spec, scoring);
        Bracket bracket = matches.isEmpty() ? null
                : new Bracket(matches.stream().map(TournamentMatchEntity::toDomain).toList(), spec.format().kind());
        return new Tournament(new TournamentId(id), new OrganizationId(organizationId), details, setup, status,
                registrations.stream().map(RegistrationEntity::toDomain).toList(), bracket, createdAt, startedAt,
                completedAt);
    }
}
