package com.connectedgames.catalog.application;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.GameTypeChanges;
import com.connectedgames.catalog.application.port.in.NewGameType;
import com.connectedgames.catalog.domain.gametype.GameMode;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorKind;
import com.connectedgames.catalog.domain.gametype.SensorSignal;
import com.connectedgames.catalog.domain.gametype.Side;
import com.connectedgames.catalog.domain.venue.Venue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.connectedgames.catalog.application.CatalogFixtures.foosball;
import static com.connectedgames.catalog.application.CatalogFixtures.table;
import static com.connectedgames.catalog.application.CatalogFixtures.venue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ManageGameTypesServiceTest {

    private static final UUID NEW_ID = UUID.randomUUID();

    private final InMemoryGameTypeRepository gameTypes = new InMemoryGameTypeRepository();
    private final InMemoryTableRepository tables = new InMemoryTableRepository();
    private final InMemorySensorRepository sensors = new InMemorySensorRepository();
    private final ManageGameTypesService service = new ManageGameTypesService(gameTypes, tables, sensors, () -> NEW_ID);

    private final Venue belvedere = venue("Bar Belvedere", "Roma");
    private final GameType foosball = foosball();
    private final GameType unused = new GameType(new GameTypeId(UUID.randomUUID()), "Calciobalilla da torneo",
            GameMode.TEAM, 2, 7);
    private final Caller gameAdmin = new Caller(Set.of(), true, false);
    private final Sensor red = new Sensor("Gol rosso", SensorKind.IR, SensorSignal.SCORE, Side.RED);
    private final Sensor blue = new Sensor("Gol blu", SensorKind.IR, SensorSignal.SCORE, Side.BLUE);

    @BeforeEach
    void setUp() {
        gameTypes.add(foosball);
        gameTypes.add(unused);
        tables.add(table(belvedere, foosball, "Calciobalilla verde - Tavolo 1", "belvedere-t1"));
    }

    private static GameTypeChanges points(int pointsToWin) {
        return new GameTypeChanges(Optional.empty(), Optional.of(pointsToWin));
    }

    private static GameTypeChanges name(String name) {
        return new GameTypeChanges(Optional.of(name), Optional.empty());
    }

    @Test
    void theGameAdminAddsAGameType() {
        GameType created = service.create(gameAdmin, new NewGameType("Calciobalilla 1 contro 1", GameMode.INDIVIDUAL, 1, 5));

        assertThat(created.id().value()).isEqualTo(NEW_ID);
        assertThat(gameTypes.findById(created.id())).contains(created);
    }

    @Test
    void onlyTheGameAdminWritesGameTypes() {
        Caller platformAdminAndManager = new Caller(Set.of(belvedere.id()), false, true);

        assertThatThrownBy(() -> service.create(platformAdminAndManager, new NewGameType("Nuovo", GameMode.TEAM, 2, 10)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.update(platformAdminAndManager, unused.id(), points(5)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.delete(platformAdminAndManager, unused.id()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.replaceSensors(platformAdminAndManager, unused.id(), List.of(red)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(gameTypes.findAll()).containsExactlyInAnyOrder(foosball, unused);
    }

    @Test
    void rulesThatDoNotFitTheModeAreABadRequest() {
        assertThatThrownBy(() -> service.create(gameAdmin, new NewGameType("Doppio", GameMode.INDIVIDUAL, 2, 10)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.create(gameAdmin, new NewGameType("Zero", GameMode.TEAM, 2, 0)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.update(gameAdmin, unused.id(), points(0)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void aNameAlreadyUsedIsAConflict() {
        assertThatThrownBy(() -> service.create(gameAdmin, new NewGameType(" Calciobalilla ", GameMode.TEAM, 2, 10)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(gameAdmin, unused.id(), name("Calciobalilla")))
                .isInstanceOf(ConflictException.class);
        assertThat(service.update(gameAdmin, foosball.id(), name("Calciobalilla")).name()).isEqualTo("Calciobalilla");
    }

    @Test
    void thePointsToWinChangeEvenWhenTablesUseTheGameType() {
        assertThat(service.update(gameAdmin, foosball.id(), points(7)).pointsToWin()).isEqualTo(7);
        assertThat(gameTypes.findById(foosball.id()).orElseThrow().pointsToWin()).isEqualTo(7);
    }

    @Test
    void aChangeKeepsTheModeAndTheParticipantsPerSide() {
        GameType changed = service.update(gameAdmin, unused.id(), new GameTypeChanges(Optional.of("Torneo"), Optional.of(5)));

        assertThat(changed.mode()).isEqualTo(unused.mode());
        assertThat(changed.participantsPerSide()).isEqualTo(unused.participantsPerSide());
        assertThat(changed.name()).isEqualTo("Torneo");
        assertThat(changed.pointsToWin()).isEqualTo(5);
    }

    @Test
    void nothingToChangeIsABadRequestAndAnUnknownGameTypeIsNotFound() {
        GameTypeId missing = new GameTypeId(UUID.randomUUID());

        assertThatThrownBy(() -> service.update(gameAdmin, unused.id(),
                new GameTypeChanges(Optional.empty(), Optional.empty())))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.update(gameAdmin, missing, points(5))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(gameAdmin, missing)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.replaceSensors(gameAdmin, missing, List.of(red)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aGameTypeIsDeletedOnlyWhenNoTableUsesIt() {
        assertThatThrownBy(() -> service.delete(gameAdmin, foosball.id())).isInstanceOf(ConflictException.class);

        service.delete(gameAdmin, unused.id());

        assertThat(gameTypes.findAll()).containsExactly(foosball);
    }

    @Test
    void theGameAdminReplacesTheSensorsOfAGameType() {
        service.replaceSensors(gameAdmin, foosball.id(), List.of(red));

        assertThat(service.replaceSensors(gameAdmin, foosball.id(), List.of(blue, red))).containsExactly(blue, red);
        assertThat(sensors.findByGameType(foosball.id())).containsExactly(blue, red);
    }

    @Test
    void aSensorListThatBreaksTheRulesIsABadRequest() {
        Sensor twin = new Sensor("gol rosso", SensorKind.CAMERA, SensorSignal.SCORE, Side.BLUE);

        assertThatThrownBy(() -> service.replaceSensors(gameAdmin, foosball.id(), List.of(red, twin)))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(sensors.findByGameType(foosball.id())).isEmpty();
    }
}
