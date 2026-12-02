import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { ConsoleDependencies } from '../composition-root'
import { ConsoleDependenciesContext } from '../dependencies'
import { TournamentManagerView } from './TournamentManagerView'

function renderView(tournaments: TournamentRepository) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const dependencies = { tournaments } as ConsoleDependencies

  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <ConsoleDependenciesContext.Provider value={dependencies}>
          <MemoryRouter>
            <TournamentManagerView />
          </MemoryRouter>
        </ConsoleDependenciesContext.Provider>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('TournamentManagerView', () => {
  it('shows an explicit empty state when the API returns no tournaments', async () => {
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([]),
      getTournament: vi.fn(),
      listRegistrations: vi.fn(),
      listMatches: vi.fn(),
      getMatch: vi.fn(),
      getStandings: vi.fn(),
    }

    renderView(tournaments)

    expect(await screen.findByText('Nessun torneo visibile per questa sessione.'))
      .toBeInTheDocument()
    expect(tournaments.listTournaments).toHaveBeenCalledOnce()
  })

  it('loads tournament details and standings through the repository', async () => {
    const tournament = {
      id: 'tournament-1',
      organizationId: 'organization-1',
      gameTypeId: 'game-type-1',
      name: 'Coppa Demo',
      status: 'IN_PROGRESS' as const,
      format: {
        type: 'ROUND_ROBIN' as const,
        legs: 1,
      },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER' as const,
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 2,
      createdAt: '2026-12-01T10:00:00.000Z',
    }
    const bracketMatch = {
      id: 'bracket-match-1',
      tournamentId: 'tournament-1',
      round: 1,
      slot: 0,
      status: 'COMPLETED' as const,
      sides: [
        { side: 'RED' as const, displayName: 'Rosso' },
        { side: 'BLUE' as const, displayName: 'Blu' },
      ],
      result: {
        source: 'MATCH' as const,
        redScore: 5,
        blueScore: 3,
        completedAt: '2026-12-01T10:00:00.000Z',
      },
    }
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listRegistrations: vi.fn().mockResolvedValue([]),
      listMatches: vi.fn().mockResolvedValue([bracketMatch]),
      getMatch: vi.fn().mockResolvedValue(bracketMatch),
      getStandings: vi.fn().mockResolvedValue([{
        rank: 1,
        participantId: 'player-1',
        displayName: 'Giocatore Uno',
        played: 1,
        wins: 1,
        draws: 0,
        losses: 0,
        points: 3,
        scoreFor: 5,
        scoreAgainst: 2,
      }]),
    }

    renderView(tournaments)

    expect(await screen.findByRole('heading', { name: 'Coppa Demo' }))
      .toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Classifica' }))

    expect(await screen.findByText('Giocatore Uno')).toBeInTheDocument()
    expect(tournaments.getTournament).toHaveBeenCalledWith('tournament-1')
    expect(tournaments.getStandings).toHaveBeenCalledWith('tournament-1')

    fireEvent.click(screen.getByRole('button', { name: 'Partite' }))
    fireEvent.click(await screen.findByRole('button', { name: /Turno 1 · COMPLETED/ }))

    expect(await screen.findByText('Risultato: 5 – 3 · fonte MATCH'))
      .toBeInTheDocument()
    expect(tournaments.getMatch)
      .toHaveBeenCalledWith('tournament-1', 'bracket-match-1')
  })
})
