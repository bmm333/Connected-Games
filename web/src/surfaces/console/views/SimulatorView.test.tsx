import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { MatchEventEnvelope, SimulatorTable } from '@domain/simulator'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { ConsoleDependencies } from '../composition-root'
import { ConsoleDependenciesContext } from '../dependencies'
import { SimulatorView } from './SimulatorView'
import { ThemeProvider } from '@ui'

const simulatorTable: SimulatorTable = {
  table: {
    id: 'table-1',
    venueId: 'venue-1',
    name: 'Tavolo Demo',
    code: 'DEMO01',
    gameTypeId: 'game-1',
    status: 'FREE',
  },
  venue: {
    id: 'venue-1',
    name: 'Arena Demo',
    city: 'Roma',
    type: 'PUBLIC',
    address: 'Via Roma 1',
    organizationId: 'organization-1',
  },
  gameType: {
    id: 'game-1',
    name: 'Foosball',
    mode: 'INDIVIDUAL',
    participantsPerSide: 1,
    pointsToWin: 5,
  },
}

describe('SimulatorView tournament match wiring', () => {
  it('starts a selected ready tournament match with its participants and match ID', async () => {
    const tournamentMatch = {
      id: 'tournament-match-1',
      tournamentId: 'tournament-1',
      round: 1,
      slot: 0,
      status: 'READY' as const,
      sides: [
        { side: 'RED' as const, participantId: 'player-red', displayName: 'Rosso' },
        { side: 'BLUE' as const, participantId: 'player-blue', displayName: 'Blu' },
      ],
    }
    const event: MatchEventEnvelope = {
      eventId: 'event-1',
      tenantId: 'organization-1',
      venueId: 'venue-1',
      tableId: 'table-1',
      matchId: 'match-1',
      seq: 1,
      type: 'MatchStarted',
      occurredAt: '2026-12-02T10:00:00.000Z',
      source: 'EMULATED',
      payload: { tournamentMatchId: 'tournament-match-1' },
    }
    const startMatch = vi.fn().mockResolvedValue(event)
    const simulator = {
      connect: vi.fn(),
      listVenues: vi.fn().mockResolvedValue([simulatorTable.venue]),
      listTables: vi.fn().mockResolvedValue([simulatorTable]),
      startMatch,
      scoreGoal: vi.fn(),
      endMatch: vi.fn(),
      subscribeAcks: vi.fn(),
      subscribeConnectionState: vi.fn(() => () => undefined),
    }
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([{
        id: 'tournament-1',
        organizationId: 'organization-1',
        gameTypeId: 'game-1',
        name: 'Coppa Demo',
        status: 'IN_PROGRESS',
        format: { type: 'ROUND_ROBIN', legs: 1 },
        scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
        participantKind: 'PLAYER',
        squadSize: 1,
        minParticipants: 2,
        registeredCount: 2,
        createdAt: '2026-12-02T09:00:00.000Z',
      }]),
      getTournament: vi.fn(),
      listRegistrations: vi.fn(),
      listMatches: vi.fn().mockResolvedValue([tournamentMatch]),
      getMatch: vi.fn(),
      getStandings: vi.fn(),
      createTournament: vi.fn(),
      updateTournament: vi.fn(),
      deleteTournament: vi.fn(),
      publishTournament: vi.fn(),
      startTournament: vi.fn(),
      cancelTournament: vi.fn(),
      registerParticipant: vi.fn(),
      updateRegistrationSeed: vi.fn(),
      withdrawRegistration: vi.fn(),
      setMatchResult: vi.fn(),
    }
    const dependencies = { simulator, tournaments } as unknown as ConsoleDependencies
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })

    render(
      <QueryClientProvider client={queryClient}>
        <ThemeProvider>
          <ConsoleDependenciesContext.Provider value={dependencies}>
            <MemoryRouter><SimulatorView /></MemoryRouter>
          </ConsoleDependenciesContext.Provider>
        </ThemeProvider>
      </QueryClientProvider>,
    )

    await screen.findByRole('option', { name: 'Turno 1 · Rosso vs Blu' })
    fireEvent.change(screen.getByLabelText('Partita pronta'), {
      target: { value: 'tournament-match-1' },
    })
    fireEvent.click(await screen.findByRole('button', { name: 'Avvia partita' }))

    expect(startMatch).toHaveBeenCalledWith(
      simulatorTable,
      {
        RED: { participantId: 'player-red', displayName: 'Rosso' },
        BLUE: { participantId: 'player-blue', displayName: 'Blu' },
      },
      { tournamentMatchId: 'tournament-match-1' },
    )
  })
})
