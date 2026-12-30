import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Match, MatchStreamStatus, TableLobbyState } from '@domain/simulator'
import { ThemeProvider } from '@ui'
import { TableCommandsView } from './TableCommandsView'

const mocks = vi.hoisted(() => ({
  venueCommands: undefined as unknown,
  listTables: vi.fn(),
  startMatch: vi.fn(),
  scoreGoal: vi.fn(),
  cancelMatch: vi.fn(),
  clearSeats: vi.fn(),
  emitLobby: undefined as ((state: TableLobbyState) => void) | undefined,
  emit: undefined as ((match: Match) => void) | undefined,
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    simulator: { listTables: mocks.listTables },
    venueCommands: mocks.venueCommands,
  }),
}))

const table = {
  table: { id: 'table-1', name: 'Tavolo 1', code: 't1' },
  venue: { id: 'venue-1' },
  gameType: { id: 'game-type', name: 'Calcio balilla', mode: 'TEAM', pointsToWin: 7 },
}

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
    mocks.venueCommands = {
      venueId: 'venue-1',
      commands: {
        startMatch: mocks.startMatch.mockResolvedValue({}),
        scoreGoal: mocks.scoreGoal.mockResolvedValue({}),
        cancelMatch: mocks.cancelMatch.mockResolvedValue({}),
        clearSeats: mocks.clearSeats.mockResolvedValue({}),
      },
      playerUrl: 'https://play.example.test',
      lobbies: {
        subscribe(_tableId: string, onState: (state: TableLobbyState) => void) {
          mocks.emitLobby = onState
          return () => undefined
        },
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
    expect(mocks.startMatch).toHaveBeenCalledWith(table)
  })

  it('shows the QR code and the seats, and frees them', async () => {
    renderView()
    await screen.findByText('Tavolo 1')
    act(() => mocks.emitLobby?.({ hubOnline: true, lobby: { joinCode: 'abc', seats: [] } }))

    expect(screen.getByTitle('QR code del tavolo Tavolo 1')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Libera i posti' })).toBeDisabled()

    act(() => mocks.emitLobby?.({
      hubOnline: true,
      lobby: { joinCode: 'def', seats: [{ side: 'RED', participantId: 'p1', displayName: 'Ada' }] },
    }))
    expect(screen.getByText('Ada')).toBeInTheDocument()
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Libera i posti' })))
    expect(mocks.clearSeats).toHaveBeenCalledExactlyOnceWith(table)

    act(() => mocks.emitLobby?.({ hubOnline: false }))
    expect(screen.queryByTitle(/QR code/)).toBeNull()
    expect(screen.getByRole('status')).toHaveTextContent('non risponde')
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
