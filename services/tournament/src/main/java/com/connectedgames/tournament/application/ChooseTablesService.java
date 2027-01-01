package com.connectedgames.tournament.application;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.ChooseTablesUseCase;
import com.connectedgames.tournament.application.port.out.TableCatalog;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.Tournament;

public final class ChooseTablesService implements ChooseTablesUseCase {

    private final TournamentRepository tournaments;
    private final VenueCatalog venues;
    private final TableCatalog tables;

    public ChooseTablesService(TournamentRepository tournaments, VenueCatalog venues, TableCatalog tables) {
        this.tournaments = tournaments;
        this.venues = venues;
        this.tables = tables;
    }

    @Override
    public TournamentMatch putOnTable(Caller caller, TournamentId id, TournamentMatchId matchId, MatchTable table) {
        Tournament tournament = Access.loadForUpdate(tournaments, caller, id);
        MatchTable current = tournament.bracket() == null ? null
                : tournament.bracket().find(matchId).map(TournamentMatch::table).orElse(null);
        boolean managesTheVenue = !tournament.details().venueIds().isEmpty()
                && caller.manages(tournament.organizationId(), table.venueId())
                && (current == null || caller.manages(tournament.organizationId(), current.venueId()));
        if (!managesTheVenue && !Access.organizes(caller, tournament)) {
            throw new ForbiddenException("Only the organizer or a manager of the venue can put a match on its tables");
        }
        Tournament updated = tournament.putOnTable(matchId, table);
        if (updated == tournament) {
            return matchOf(updated, matchId);
        }
        requireTableOf(tournament, table);
        tournaments.save(updated);
        return matchOf(updated, matchId);
    }

    @Override
    public TournamentMatch freeTable(Caller caller, TournamentId id, TournamentMatchId matchId) {
        Tournament tournament = Access.loadForUpdate(tournaments, caller, id);
        MatchTable table = tournament.bracket() == null ? null : matchOf(tournament, matchId).table();
        OrganizationId organization = tournament.organizationId();
        boolean allowed = Access.organizes(caller, tournament) || (table == null
                ? caller.managesAny(organization, tournament.details().venueIds())
                : caller.manages(organization, table.venueId()));
        if (!allowed) {
            throw new ForbiddenException("Only the organizer or a manager of the venue can free its tables");
        }
        Tournament updated = tournament.freeTable(matchId);
        if (updated != tournament) {
            tournaments.save(updated);
        }
        return matchOf(updated, matchId);
    }

    private void requireTableOf(Tournament tournament, MatchTable table) {
        if (tournament.details().venueIds().isEmpty()) {
            OrganizationId owner = venues.organizationOf(table.venueId())
                    .orElseThrow(() -> new IllegalArgumentException("The venue does not exist"));
            if (!owner.equals(tournament.organizationId())) {
                throw new IllegalArgumentException("The venue is not of the organization of the tournament");
            }
        }
        GameTypeId game = tables.gameTypeOf(table.venueId(), table.tableId())
                .orElseThrow(() -> new IllegalArgumentException("The table is not a table of the venue"));
        if (!game.equals(tournament.setup().gameTypeId())) {
            throw new IllegalArgumentException("The table is not for the game of the tournament");
        }
    }

    private static TournamentMatch matchOf(Tournament tournament, TournamentMatchId matchId) {
        return tournament.bracket().find(matchId).orElseThrow(() -> new UnknownTournamentMatchException(matchId));
    }
}
