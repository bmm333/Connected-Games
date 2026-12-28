import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LobbyView } from './LobbyView'

const mocks = vi.hoisted(() => ({
  getStoredSession: vi.fn(),
  listVenues: vi.fn(),
  listTables: vi.fn(),
  getCurrentMatch: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: { getStoredSession: mocks.getStoredSession },
    catalog: {
      listVenues: mocks.listVenues,
      listTables: mocks.listTables,
    },
    matches: { getCurrentMatch: mocks.getCurrentMatch },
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
      ? [
        // The status is the one of the seed: it says the opposite of what is being played.
        { id: 'table-2', venueId, name: 'Tavolo Due', code: 'due-t2', gameTypeId: 'game', status: 'FREE' },
        { id: 'table-3', venueId, name: 'Tavolo Tre', code: 'due-t3', gameTypeId: 'game', status: 'OCCUPIED' },
      ]
      : [])
    mocks.getCurrentMatch.mockResolvedValue(undefined)
  })

  function renderLobby() {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <LobbyView />
        </MemoryRouter>
      </QueryClientProvider>,
    )
  }

  const row = (name: string) => screen.getAllByText(name).at(-1)!.closest('li') as HTMLElement

  it('takes the matches being played from the match service, not from the catalog', async () => {
    mocks.getCurrentMatch.mockImplementation(async (tableId: string) =>
      tableId === 'table-2' ? { id: 'match-1', tableId, status: 'IN_PROGRESS' } : undefined)
    renderLobby()

    expect(await screen.findByRole('link', { name: 'Apri partita' })).toHaveAttribute('href', '/match/table-2')
    expect(screen.getAllByText('Tavolo Due')).toHaveLength(2)
    expect(screen.getAllByText('Tavolo Tre')).toHaveLength(1)
    expect(within(row('Tavolo Due')).getByRole('link', { name: 'Partita' })).toHaveAttribute('href', '/match/table-2')
    expect(within(row('Tavolo Tre')).getByRole('link', { name: 'Dettagli' })).toHaveAttribute('href', '/table/due-t3')
    expect(within(row('Tavolo Tre')).getByText('Libero')).toBeInTheDocument()
    expect(mocks.listTables).toHaveBeenCalledTimes(2)
  })

  it.each([
    ['fails', () => Promise.reject(new Error('HTTP 503'))],
    ['never answers', () => new Promise(() => undefined)],
  ])('shows the other matches when a table %s', async (_case, answer) => {
    mocks.getCurrentMatch.mockImplementation((tableId: string) =>
      tableId === 'table-2' ? Promise.resolve({ id: 'match-1', tableId, status: 'IN_PROGRESS' }) : answer())
    renderLobby()

    expect(await screen.findByRole('link', { name: 'Apri partita' })).toHaveAttribute('href', '/match/table-2')
    expect(within(row('Tavolo Tre')).getByRole('link', { name: 'Dettagli' })).toBeInTheDocument()
    // Nobody knows if it is free.
    expect(within(row('Tavolo Tre')).queryByText('Libero')).not.toBeInTheDocument()
  })

  it('says when a table does not answer', async () => {
    mocks.getCurrentMatch.mockImplementation(async (tableId: string) => {
      if (tableId === 'table-3') throw new Error('HTTP 503')
      return undefined
    })
    renderLobby()

    expect(await screen.findByRole('alert')).toHaveTextContent('Di alcuni tavoli non si sa')
  })

  it.each([
    ['no table has a match', undefined],
    ['the last match is over', { id: 'match-1', status: 'COMPLETED' }],
  ])('has no section of matches when %s', async (_case, match) => {
    mocks.getCurrentMatch.mockResolvedValue(match)
    renderLobby()

    expect(await screen.findAllByRole('link', { name: 'Dettagli' })).toHaveLength(2)
    await waitFor(() => expect(mocks.getCurrentMatch).toHaveBeenCalledTimes(2))
    expect(screen.queryByText('Partite in corso')).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
