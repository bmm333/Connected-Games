import { QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthenticationRefreshError } from '@infrastructure/api/AuthenticatedFetch'
import { createApplicationQueryClient } from '@shared/api'
import { ThemeProvider } from '@ui'
import { PlayerRouter } from './router'

const mocks = vi.hoisted(() => ({
  getStoredSession: vi.fn(),
  listVenues: vi.fn(),
}))

vi.mock('./composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: {
      getStoredSession: mocks.getStoredSession,
      scanner: { isAvailable: async () => false, scan: vi.fn(), stop: vi.fn() },
      createGuestSession: vi.fn(),
      pairDevice: vi.fn(),
    },
    catalog: { listVenues: mocks.listVenues, listTables: async () => [], listGameTypes: async () => [] },
    matches: { getCurrentMatch: async () => undefined },
  }),
}))

const guest = {
  id: 'session-id',
  kind: 'guest',
  displayName: 'Tester',
  token: { accessToken: 'token', refreshToken: 'refresh' },
  surface: 'player',
  createdAt: new Date().toISOString(),
}

function openPlayer(path: string) {
  window.location.hash = `#${path}`
  const queryClient = createApplicationQueryClient()
  render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider><PlayerRouter /></ThemeProvider>
    </QueryClientProvider>,
  )
  return queryClient
}

describe('session of a player', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.listVenues.mockResolvedValue([])
  })

  it('takes a player with a session from the entry page to the lobby', async () => {
    mocks.getStoredSession.mockResolvedValue(guest)
    openPlayer('/')

    expect(await screen.findByRole('heading', { name: 'Ciao, Tester' })).toBeInTheDocument()
  })

  it.each(['/', '/lobby'])('asks for a nickname on %s when the session is over', async (path) => {
    mocks.getStoredSession.mockResolvedValue(undefined)
    openPlayer(path)

    expect(await screen.findByLabelText('Nickname')).toBeInTheDocument()
  })

  it('goes back to the nickname form when the session cannot be renewed', async () => {
    let renewed = true
    mocks.getStoredSession.mockImplementation(async () => (renewed ? guest : undefined))
    mocks.listVenues.mockImplementation(async () => {
      renewed = false
      throw new AuthenticationRefreshError(new Error('HTTP 401'))
    })
    const queryClient = openPlayer('/lobby')

    expect(await screen.findByLabelText('Nickname')).toBeInTheDocument()
    // The lobby can read the session once more while it leaves: it must find none, never the old one.
    await waitFor(() => {
      for (const query of queryClient.getQueryCache().findAll({ queryKey: ['auth'] })) {
        expect(query.state.data).toBeNull()
      }
    })
    expect(mocks.listVenues).toHaveBeenCalledOnce()
  })
})
