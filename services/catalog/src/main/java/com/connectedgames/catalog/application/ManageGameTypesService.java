package com.connectedgames.catalog.application;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.GameTypeChanges;
import com.connectedgames.catalog.application.port.in.ManageGameTypesUseCase;
import com.connectedgames.catalog.application.port.in.NewGameType;
import com.connectedgames.catalog.application.port.out.GameTypeRepository;
import com.connectedgames.catalog.application.port.out.SensorRepository;
import com.connectedgames.catalog.application.port.out.TableRepository;
import com.connectedgames.catalog.domain.gametype.GameType;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.gametype.Sensor;
import com.connectedgames.catalog.domain.gametype.SensorList;

public final class ManageGameTypesService implements ManageGameTypesUseCase {

    private final GameTypeRepository gameTypes;
    private final TableRepository tables;
    private final SensorRepository sensors;
    private final Supplier<UUID> ids;

    public ManageGameTypesService(GameTypeRepository gameTypes, TableRepository tables, SensorRepository sensors,
                                  Supplier<UUID> ids) {
        this.gameTypes = gameTypes;
        this.tables = tables;
        this.sensors = sensors;
        this.ids = ids;
    }

    @Override
    public GameType create(Caller caller, NewGameType request) {
        Access.requireGameAdmin(caller);
        GameType gameType = valid(() -> new GameType(new GameTypeId(ids.get()), request.name(), request.mode(),
                request.participantsPerSide(), request.pointsToWin()));
        if (gameTypes.existsByName(gameType.name())) {
            throw new ConflictException("A game type named " + gameType.name() + " already exists");
        }
        gameTypes.save(gameType);
        return gameType;
    }

    @Override
    public GameType update(Caller caller, GameTypeId gameTypeId, GameTypeChanges changes) {
        Access.requireGameAdmin(caller);
        GameType gameType = load(gameTypeId);
        if (changes.isEmpty()) {
            throw new InvalidRequestException("Nothing to change");
        }
        GameType changed = valid(() -> new GameType(gameType.id(), changes.name().orElse(gameType.name()),
                gameType.mode(), gameType.participantsPerSide(), changes.pointsToWin().orElse(gameType.pointsToWin())));
        if (!changed.name().equals(gameType.name()) && gameTypes.existsByName(changed.name())) {
            throw new ConflictException("A game type named " + changed.name() + " already exists");
        }
        gameTypes.save(changed);
        return changed;
    }

    @Override
    public void delete(Caller caller, GameTypeId gameTypeId) {
        Access.requireGameAdmin(caller);
        GameType gameType = load(gameTypeId);
        if (tables.existsByGameType(gameType.id())) {
            throw new ConflictException("Tables use this game type: it cannot be deleted");
        }
        gameTypes.delete(gameType.id());
    }

    @Override
    public List<Sensor> replaceSensors(Caller caller, GameTypeId gameTypeId, List<Sensor> requested) {
        Access.requireGameAdmin(caller);
        GameType gameType = load(gameTypeId);
        SensorList list = valid(() -> new SensorList(requested));
        sensors.replace(gameType.id(), list);
        return list.sensors();
    }

    private GameType load(GameTypeId gameTypeId) {
        return gameTypes.findByIdForUpdate(gameTypeId)
                .orElseThrow(() -> new NotFoundException("Game type " + gameTypeId.value() + " does not exist"));
    }

    private static <T> T valid(Supplier<T> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }
}
