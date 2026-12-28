package com.connectedgames.catalog.application;

import java.util.UUID;
import java.util.function.Supplier;

import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageVenuesUseCase;
import com.connectedgames.catalog.application.port.in.NewVenue;
import com.connectedgames.catalog.application.port.in.VenueChanges;
import com.connectedgames.catalog.application.port.out.OrganizationRepository;
import com.connectedgames.catalog.application.port.out.TableRepository;
import com.connectedgames.catalog.application.port.out.VenueRepository;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;

public final class ManageVenuesService implements ManageVenuesUseCase {

    private final OrganizationRepository organizations;
    private final VenueRepository venues;
    private final TableRepository tables;
    private final Supplier<UUID> ids;

    public ManageVenuesService(OrganizationRepository organizations, VenueRepository venues, TableRepository tables,
                               Supplier<UUID> ids) {
        this.organizations = organizations;
        this.venues = venues;
        this.tables = tables;
        this.ids = ids;
    }

    @Override
    public Venue create(Caller caller, NewVenue request) {
        Access.requirePlatformAdmin(caller);
        if (organizations.findById(request.organizationId()).isEmpty()) {
            throw new InvalidRequestException("Organization " + request.organizationId().value() + " does not exist");
        }
        Venue venue = Valid.of(() -> new Venue(new VenueId(ids.get()), request.organizationId(), request.name(),
                request.address(), request.city(), request.type()));
        venues.save(venue);
        return venue;
    }

    @Override
    public Venue update(Caller caller, VenueId venueId, VenueChanges changes) {
        Access.requirePlatformAdmin(caller);
        Venue venue = load(venueId);
        if (changes.isEmpty()) {
            throw new InvalidRequestException("Nothing to change");
        }
        Venue changed = Valid.of(() -> new Venue(venue.id(), venue.organizationId(),
                changes.name().orElse(venue.name()),
                changes.address().orElse(venue.address()),
                changes.city().orElse(venue.city()),
                changes.type().orElse(venue.type())));
        venues.save(changed);
        return changed;
    }

    @Override
    public void delete(Caller caller, VenueId venueId) {
        Access.requirePlatformAdmin(caller);
        Venue venue = load(venueId);
        if (tables.existsByVenue(venue.id())) {
            throw new ConflictException("The venue still has tables: delete them first");
        }
        venues.delete(venue.id());
    }

    private Venue load(VenueId venueId) {
        return venues.findByIdForUpdate(venueId)
                .orElseThrow(() -> new NotFoundException("Venue " + venueId.value() + " does not exist"));
    }
}
