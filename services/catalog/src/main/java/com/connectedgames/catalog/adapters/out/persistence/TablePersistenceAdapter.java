package com.connectedgames.catalog.adapters.out.persistence;

import com.connectedgames.catalog.application.port.out.TableRepository;
import com.connectedgames.catalog.domain.gametype.GameTypeId;
import com.connectedgames.catalog.domain.table.QrCode;
import com.connectedgames.catalog.domain.table.Table;
import com.connectedgames.catalog.domain.table.TableId;
import com.connectedgames.catalog.domain.venue.VenueId;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** Implements the TableRepository port with JPA. */
@Component
class TablePersistenceAdapter implements TableRepository {

    private final GameTableJpaRepository jpa;

    TablePersistenceAdapter(GameTableJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Table> findByIdForUpdate(TableId id) {
        return jpa.findByIdForUpdate(id.value()).map(GameTableEntity::toDomain);
    }

    @Override
    public Optional<Table> findByCode(QrCode code) {
        return jpa.findByQrCode(code.value()).map(GameTableEntity::toDomain);
    }

    @Override
    public List<Table> findByVenue(VenueId venueId) {
        return jpa.findByVenueIdOrderByName(venueId.value()).stream().map(GameTableEntity::toDomain).toList();
    }

    @Override
    public boolean existsByVenueAndName(VenueId venueId, String name) {
        return jpa.existsByVenueIdAndName(venueId.value(), name);
    }

    @Override
    public boolean existsByGameType(GameTypeId gameTypeId) {
        return jpa.existsByGameTypeId(gameTypeId.value());
    }

    @Override
    public boolean existsByVenue(VenueId venueId) {
        return jpa.existsByVenueId(venueId.value());
    }

    @Override
    public void save(Table table) {
        jpa.saveAndFlush(GameTableEntity.from(table));
    }

    @Override
    public void delete(TableId id) {
        jpa.deleteById(id.value());
        jpa.flush();
    }
}
