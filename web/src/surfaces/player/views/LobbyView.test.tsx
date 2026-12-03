import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LobbyView } from './LobbyView'

const mocks = vi.hoisted(() => ({
  getStoredSession: vi.fn(),
  listVenues: vi.fn(),
  listTables: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: { getStoredSession: mocks.getStoredSession },
    catalog: {
      listVenues: mocks.listVenues,
      listTables: mocks.listTables,
    },
  }),
}))

describe('LobbyView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.getStoredSession.mockResolvedValue({
      id: 'guest-session-id',
      kind: 'guest',
      displayName: 'Player',
      token: { accessToken: 'guest-token', refreshToken: 'guest-refresh' },
      surface: 'player',
      createdAt: '2026-12-02T10:00:00.000Z',
    })
    mocks.listVenues.mockResolvedValue([
      { id: 'venue-1', name: 'Locale Uno', city: 'Milano', type: 'PUBLIC' },
      { id: 'venue-2', name: 'Locale Due', city: 'Roma', type: 'PRIVATE' },
    ])
    mocks.listTables.mockImplementation(async (venueId: string) => venueId === 'venue-2'
      ? [{
        id: 'table-2',
        venueId,
        name: 'Tavolo Due',
        code: 'TABLE2',
        gameTypeId: 'game-type-2',
        status: 'OCCUPIED',
      }]
      : [])
  })

  it('loads tables for every venue and links occupied tables to Match', async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <LobbyView />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    expect(await screen.findAllByText('Locale Due')).toHaveLength(2)
    expect(screen.getAllByText('Tavolo Due')).toHaveLength(2)
    expect(mocks.listTables).toHaveBeenCalledTimes(2)
    expect(mocks.listTables).toHaveBeenCalledWith('venue-1')
    expect(mocks.listTables).toHaveBeenCalledWith('venue-2')
    expect(screen.getByRole('link', { name: 'Apri partita' })).toHaveAttribute('href', '/match/table-2')
  })
})
