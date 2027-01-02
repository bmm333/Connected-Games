import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { UsersView } from './UsersView'

const mocks = vi.hoisted(() => ({
  getCurrentSession: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    consoleAuth: { getCurrentSession: mocks.getCurrentSession },
  }),
}))

function renderView() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <MemoryRouter>
          <UsersView />
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('UsersView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('shows only the current authenticated Console profile', async () => {
    mocks.getCurrentSession.mockResolvedValue({
      user: {
        id: 'user-1',
        name: 'Giulia Ferri',
        email: 'giulia@example.com',
        playerId: 'player-1',
        organizationId: 'organization-1',
        venueId: 'venue-1',
        venueIds: ['venue-1'],
      },
      role: 'venue_manager',
      permissions: ['overview:view'],
      token: { accessToken: 'access-token' },
      expiresAt: '2027-01-01T00:00:00.000Z',
    })

    renderView()

    expect(await screen.findByRole('heading', { name: 'Giulia Ferri' }))
      .toBeInTheDocument()
    expect(screen.getByText('giulia@example.com')).toBeInTheDocument()
    expect(screen.getByText('player-1')).toBeInTheDocument()
    expect(screen.getByText('organization-1')).toBeInTheDocument()
    expect(screen.getByText('Venue ID')).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Locali gestiti' })).toHaveTextContent('venue-1')
    expect(screen.getByRole('list', { name: 'Permessi' }))
      .toHaveTextContent('Vedere panoramica, statistiche e simulatore')
  })

  it('shows every venue managed by the current user', async () => {
    mocks.getCurrentSession.mockResolvedValue({
      user: {
        id: 'user-1',
        name: 'Giulia Ferri',
        email: 'giulia@example.com',
        organizationId: 'organization-1',
        venueId: 'venue-1',
        venueIds: ['venue-1', 'venue-2'],
      },
      role: 'venue_manager',
      permissions: ['tournaments:write'],
      token: { accessToken: 'access-token' },
      expiresAt: '2027-01-01T00:00:00.000Z',
    })

    renderView()

    const venues = await screen.findByRole('list', { name: 'Locali gestiti' })
    expect(screen.getByText('Venue ID gestiti')).toBeInTheDocument()
    expect(within(venues).getAllByRole('listitem').map((item) => item.textContent))
      .toEqual(['venue-1', 'venue-2'])
  })

  it('tells a user without permissions to ask for a role', async () => {
    mocks.getCurrentSession.mockResolvedValue({
      user: { id: 'user-2', name: 'Mario Neri', email: 'mario@example.com' },
      role: 'player',
      permissions: [],
      token: { accessToken: 'access-token' },
      expiresAt: '2027-01-01T00:00:00.000Z',
    })

    renderView()

    expect(await screen.findByText(/Nessun permesso/)).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Locali gestiti' })).not.toBeInTheDocument()
  })

  it('shows an explicit empty state when no current user is available', async () => {
    mocks.getCurrentSession.mockResolvedValue(undefined)

    renderView()

    expect(await screen.findByText('Nessun profilo utente disponibile.'))
      .toBeInTheDocument()
  })

  it('shows profile errors and allows a retry', async () => {
    mocks.getCurrentSession
      .mockRejectedValueOnce(new Error('Identity unavailable'))
      .mockResolvedValueOnce(undefined)

    renderView()

    expect(await screen.findByText('Identity unavailable')).toBeInTheDocument()
    screen.getByRole('button', { name: 'Riprova' }).click()
    expect(await screen.findByText('Nessun profilo utente disponibile.'))
      .toBeInTheDocument()
  })
})
