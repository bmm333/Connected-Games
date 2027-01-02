import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Match, MatchStreamStatus } from '@domain/simulator'
import type { Tournament, TournamentMatch } from '@domain/tournament/TournamentRepository'
import { ThemeProvider } from '@ui'
import { TableCommandsView } from './TableCommandsView'

const mocks = vi.hoisted(() => ({
  venueCommands: undefined as unknown,
  listTables: vi.fn(),
  listTournaments: vi.fn(),
  listMatches: vi.fn(),
  startMatch: vi.fn(),
  scoreGoal: vi.fn(),
  cancelMatch: vi.fn(),
  emit: undefined as ((match: Match) => void) | undefined,
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    simulator: { listTables: mocks.listTables },
    tournaments: { listTournaments: mocks.listTournaments, listMatches: mocks.listMatches },
    venueCommands: mocks.venueCommands,
  }),
}))

const table = {
  table: { id: 'table-1', name: 'Tavolo 1' },
  venue: { id: 'venue-1' },
  gameType: { id: 'game-type', name: 'Calcio balilla', mode: 'TEAM', pointsToWin: 7 },
}

const secondTable = {
  ...table,
  table: { id: 'table-2', name: 'Tavolo 2' },
}

const tournament = { id: 'tournament-1', name: 'Coppa Demo' } as Tournament

const readyMatch = {
  id: 'tournament-match-1',
  tournamentId: 'tournament-1',
  round: 1,
  slot: 0,
  status: 'READY',
  sides: [
    { side: 'RED', participantId: 'player-red', displayName: 'Rosso' },
    { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu' },
  ],
  table: { venueId: 'venue-1', tableId: 'table-1' },
} as TournamentMatch

const otherTableMatch = {
  ...readyMatch,
  id: 'tournament-match-2',
  sides: [
    { side: 'RED', participantId: 'player-green', displayName: 'Verde' },
    { side: 'BLUE', participantId: 'player-yellow', displayName: 'Giallo' },
  ],
  table: { venueId: 'venue-1', tableId: 'table-2' },
} as TournamentMatch

const liveMatch = {
  id: 'match-1',
  tableId: 'table-1',
  venueId: 'venue-1',
  gameTypeId: 'game-type',
  status: 'IN_PROGRESS',
  mode: 'TEAM',
  pointsToWin: 7,
  sides: [{ side: 'RED', score: 3 }, { side: 'BLUE', score: 1 }],
  startedAt: '2026-12-12T18:00:00.000Z',
} as Match

function renderView() {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ThemeProvider>
        <MemoryRouter>
          <TableCommandsView />
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('TableCommandsView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.listTables.mockResolvedValue([table])
    mocks.listTournaments.mockResolvedValue([])
    mocks.listMatches.mockResolvedValue([])
    mocks.venueCommands = {
      venueId: 'venue-1',
      commands: {
        startMatch: mocks.startMatch.mockResolvedValue({}),
        scoreGoal: mocks.scoreGoal.mockResolvedValue({}),
        cancelMatch: mocks.cancelMatch.mockResolvedValue({}),
      },
      status: {
        subscribe(_tableId: string, onMatch: (match: Match) => void, onStatus: (status: MatchStreamStatus) => void) {
          mocks.emit = onMatch
          onStatus('connected')
          return () => undefined
        },
      },
    }
  })

  it('explains how to configure the venue broker when it is missing', () => {
    mocks.venueCommands = undefined
    renderView()

    expect(screen.getByText(/Broker del locale non configurato/)).toBeInTheDocument()
  })

  it('starts a match on a free table of the venue', async () => {
    renderView()

    fireEvent.click(await screen.findByRole('button', { name: 'Avvia partita' }))

    expect(mocks.listTables).toHaveBeenCalledWith('venue-1')
    expect(mocks.startMatch).toHaveBeenCalledWith(table, undefined)
  })

  it('starts the tournament match put on the table with its players', async () => {
    mocks.listTables.mockResolvedValue([table, secondTable])
    mocks.listTournaments.mockResolvedValue([tournament])
    mocks.listMatches.mockResolvedValue([readyMatch, otherTableMatch])
    renderView()

    const card = (await screen.findByText('Tavolo 1')).closest('.cg-card') as HTMLElement
    await within(card).findByRole('option', { name: 'Coppa Demo · Turno 1 · Rosso vs Blu' })
    expect(mocks.listTournaments).toHaveBeenCalledWith({ status: 'IN_PROGRESS', venueId: 'venue-1', limit: 100 })
    expect(mocks.listMatches).toHaveBeenCalledWith('tournament-1', { status: 'READY', venueId: 'venue-1', limit: 500 })
    expect(within(card).queryByRole('option', { name: /Verde vs Giallo/ })).not.toBeInTheDocument()

    fireEvent.change(within(card).getByLabelText('Partita del torneo'), { target: { value: 'tournament-match-1' } })
    await act(async () => fireEvent.click(within(card).getByRole('button', { name: 'Avvia partita' })))

    expect(mocks.startMatch).toHaveBeenCalledWith(table, readyMatch)
    expect(within(card).getByLabelText('Partita del torneo')).toHaveValue('')
  })

  it('does not offer again the tournament match just played on the table', async () => {
    mocks.listTournaments.mockResolvedValue([tournament])
    mocks.listMatches.mockResolvedValue([readyMatch])
    renderView()
    await screen.findByRole('option', { name: 'Coppa Demo · Turno 1 · Rosso vs Blu' })

    act(() => mocks.emit?.({ ...liveMatch, status: 'COMPLETED', tournamentMatchId: 'tournament-match-1' }))

    expect(screen.queryByLabelText('Partita del torneo')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Avvia partita' }))
    expect(mocks.startMatch).toHaveBeenCalledWith(table, undefined)
  })

  it('still starts friendly matches when the tournaments cannot be read', async () => {
    mocks.listTournaments.mockRejectedValue(new Error('offline'))
    renderView()

    expect(await screen.findByText(/Partite dei tornei non disponibili/)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Avvia partita' }))
    expect(mocks.startMatch).toHaveBeenCalledWith(table, undefined)
  })

  it('shows the score from the hub and sends goals and cancel while the match is live', async () => {
    renderView()
    await screen.findByText('Tavolo 1')
    act(() => mocks.emit?.(liveMatch))

    expect(screen.getByLabelText('Punteggio')).toHaveTextContent('3 – 1')
    // One command at a time: the buttons stay disabled until the hub broker accepts it
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Gol blu' })))
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Annulla partita' })))

    expect(mocks.scoreGoal).toHaveBeenCalledWith(table, 'BLUE')
    expect(mocks.cancelMatch).toHaveBeenCalledWith(table)
  })
})
