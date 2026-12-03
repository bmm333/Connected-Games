import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ProfileView } from './ProfileView'

const mocks = vi.hoisted(() => ({
  getStoredSession: vi.fn(),
  getCurrentUser: vi.fn(),
  getParticipantSummary: vi.fn(),
  logout: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: {
      getStoredSession: mocks.getStoredSession,
      getCurrentUser: mocks.getCurrentUser,
      logout: mocks.logout,
    },
    stats: { getParticipantSummary: mocks.getParticipantSummary },
  }),
}))

function renderProfile() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/profile']}>
        <Routes>
          <Route path="/profile" element={<ProfileView />} />
          <Route path="/login" element={<p>Login page</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('ProfileView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.getStoredSession.mockResolvedValue({
      id: 'session-id',
      kind: 'user',
      playerId: 'player-id',
      displayName: 'Session Name',
      token: { accessToken: 'access-token', refreshToken: 'refresh-token' },
      surface: 'player',
      createdAt: '2026-12-02T10:00:00.000Z',
    })
    mocks.getCurrentUser.mockResolvedValue({
      id: 'user-id',
      displayName: 'Identity Name',
      email: 'player@example.test',
      playerId: 'player-id',
    })
    mocks.getParticipantSummary.mockResolvedValue({ matches: 3 })
    mocks.logout.mockResolvedValue(undefined)
  })

  it('loads the authoritative Identity profile for registered users', async () => {
    renderProfile()

    expect(await screen.findByText('Identity Name')).toBeInTheDocument()
    expect(screen.getByText('player@example.test')).toBeInTheDocument()
    expect(mocks.getCurrentUser).toHaveBeenCalledOnce()
  })

  it('revokes the session and navigates to login on logout', async () => {
    renderProfile()

    fireEvent.click(await screen.findByRole('button', { name: 'Esci' }))

    expect(await screen.findByText('Login page')).toBeInTheDocument()
    expect(mocks.logout).toHaveBeenCalledOnce()
  })

  it('does not request the user-only profile endpoint for guests', async () => {
    mocks.getStoredSession.mockResolvedValue({
      id: 'guest-session-id',
      kind: 'guest',
      playerId: 'guest-player-id',
      displayName: 'Guest',
      token: { accessToken: 'guest-token', refreshToken: 'guest-refresh' },
      surface: 'player',
      createdAt: '2026-12-02T10:00:00.000Z',
    })

    renderProfile()

    expect(await screen.findByText('Guest')).toBeInTheDocument()
    expect(mocks.getCurrentUser).not.toHaveBeenCalled()
  })
})
