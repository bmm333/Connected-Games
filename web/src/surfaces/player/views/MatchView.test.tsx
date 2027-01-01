import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Match } from '@domain/simulator'
import { ThemeProvider } from '@ui'
import { MatchView } from './MatchView'

const mocks = vi.hoisted(() => ({
  listTables: vi.fn(),
  getCurrentMatch: vi.fn(),
  getMatch: vi.fn(),
  getMatchTimeline: vi.fn(),
  subscribe: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    catalog: { listTables: mocks.listTables },
    matches: {
      getCurrentMatch: mocks.getCurrentMatch,
      getMatch: mocks.getMatch,
      getMatchTimeline: mocks.getMatchTimeline,
      subscribe: mocks.subscribe,
    },
  }),
}))

const match: Match = {
  id: 'match-id',
  tableId: 'table-id',
  venueId: 'venue-id',
  gameTypeId: 'game-type-id',
  status: 'COMPLETED',
  mode: 'INDIVIDUAL',
  pointsToWin: 5,
  sides: [
    { side: 'RED', displayName: 'Rosso', score: 5 },
    { side: 'BLUE', displayName: 'Blu', score: 3 },
  ],
  startedAt: '2026-12-02T10:00:00.000Z',
  endedAt: '2026-12-02T10:03:00.000Z',
}

describe('MatchView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.listTables.mockResolvedValue([])
    mocks.getCurrentMatch.mockResolvedValue(match)
    mocks.getMatch.mockResolvedValue(match)
    mocks.getMatchTimeline.mockResolvedValue([
      { seq: 1, type: 'MatchStarted', occurredAt: '2026-12-02T10:00:00.000Z' },
      { seq: 2, type: 'GoalScored', occurredAt: '2026-12-02T10:01:00.000Z', side: 'RED' },
      { seq: 3, type: 'MatchEnded', occurredAt: '2026-12-02T10:03:00.000Z' },
    ])
    mocks.subscribe.mockImplementation((
      _tableId: string,
      onMatch: (current: Match) => void,
      onStatus: (status: 'connecting' | 'connected' | 'disconnected' | 'retrying' | 'error') => void,
    ) => {
      onStatus('connected')
      onMatch(match)
      return vi.fn()
    })
  })

  it('shows the name of the table also without a match and without a session', async () => {
    mocks.getCurrentMatch.mockResolvedValue(undefined)
    mocks.subscribe.mockReturnValue(vi.fn())
    render(
      <QueryClientProvider client={new QueryClient()}>
        <ThemeProvider>
          <MemoryRouter initialEntries={[{ pathname: '/match/table-id', state: { tableName: 'Tavolo Uno' } }]}>
            <Routes>
              <Route path="/match/:id" element={<MatchView />} />
            </Routes>
          </MemoryRouter>
        </ThemeProvider>
      </QueryClientProvider>,
    )

    expect(await screen.findByText(/Nessuna partita attiva/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Tavolo Uno' })).toBeInTheDocument()
    expect(mocks.listTables).not.toHaveBeenCalled()
  })

  it('loads the match detail and timeline for a completed match', async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <QueryClientProvider client={queryClient}>
        <ThemeProvider>
          <MemoryRouter initialEntries={['/match/table-id']}>
            <Routes>
              <Route path="/match/:id" element={<MatchView />} />
            </Routes>
          </MemoryRouter>
        </ThemeProvider>
      </QueryClientProvider>,
    )

    expect(await screen.findByText(/Partita conclusa/)).toBeInTheDocument()
    expect(await screen.findByText('Gol di Rosso')).toBeInTheDocument()
    expect(screen.getByText('1–0')).toBeInTheDocument()
    expect(screen.getByText(/^1:00, ore/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Torna alla lobby' })).toHaveAttribute('href', '/lobby')
    expect(mocks.getMatch).toHaveBeenCalledWith('match-id')
    expect(mocks.getMatchTimeline).toHaveBeenCalledWith('match-id')
  })
})
