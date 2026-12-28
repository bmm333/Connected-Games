import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router'
import { ThemeProvider } from '@ui'
import { renderWithProviders, screen, waitFor } from '../../../test/test-utils'
import { StatisticsView } from './StatisticsView'

const mocks = vi.hoisted(() => ({
  getStoredSession: vi.fn(),
  getParticipantSummary: vi.fn(),
  getParticipantMatches: vi.fn(),
  getMatchResult: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: { getStoredSession: mocks.getStoredSession },
    stats: {
      getParticipantSummary: mocks.getParticipantSummary,
      getParticipantMatches: mocks.getParticipantMatches,
      getMatchResult: mocks.getMatchResult,
    },
  }),
}))

describe('StatisticsView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.getParticipantSummary.mockResolvedValue({
      participantId: 'player-profile-id',
      matches: 0,
      wins: 0,
      losses: 0,
      draws: 0,
      pointsFor: 0,
      pointsAgainst: 0,
      byGameType: [],
    })
    mocks.getParticipantMatches.mockResolvedValue([])
    mocks.getMatchResult.mockResolvedValue(undefined)
  })

  it('uses the guest or user player ID for Stats, not the session ID', async () => {
    mocks.getStoredSession.mockResolvedValue({
      id: 'session-id',
      kind: 'guest',
      playerId: 'player-profile-id',
      token: { accessToken: 'access-token' },
      surface: 'player',
      createdAt: '2026-11-30T10:00:00.000Z',
    })

    renderWithProviders(
      <ThemeProvider><MemoryRouter><StatisticsView /></MemoryRouter></ThemeProvider>,
    )

    await waitFor(() => {
      expect(mocks.getParticipantSummary)
        .toHaveBeenCalledWith('player-profile-id')
    })
    await waitFor(() => {
      expect(mocks.getParticipantMatches)
        .toHaveBeenCalledWith('player-profile-id', { limit: 20 })
    })
    expect(mocks.getParticipantSummary).not.toHaveBeenCalledWith('session-id')
  })

  it('does not call Stats with a session ID when the session has no player profile', async () => {
    mocks.getStoredSession.mockResolvedValue({
      id: 'device-session-id',
      kind: 'device',
      token: { accessToken: 'access-token' },
      surface: 'player',
      createdAt: '2026-11-30T10:00:00.000Z',
    })

    renderWithProviders(
      <ThemeProvider><MemoryRouter><StatisticsView /></MemoryRouter></ThemeProvider>,
    )

    expect(await screen.findByText(/Crea una sessione ospite o accedi/i))
      .toBeInTheDocument()
    expect(mocks.getParticipantSummary).not.toHaveBeenCalled()
  })

  it('shows the empty state when Stats has no completed matches for the player', async () => {
    mocks.getStoredSession.mockResolvedValue({
      id: 'session-id',
      kind: 'guest',
      playerId: 'player-profile-id',
      token: { accessToken: 'access-token' },
      surface: 'player',
      createdAt: '2026-11-30T10:00:00.000Z',
    })
    mocks.getParticipantSummary.mockResolvedValue(undefined)

    renderWithProviders(
      <ThemeProvider><MemoryRouter><StatisticsView /></MemoryRouter></ThemeProvider>,
    )

    expect(await screen.findByText('Nessuna partita completata finora.'))
      .toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('loads a match result from the participant history', async () => {
    mocks.getStoredSession.mockResolvedValue({
      id: 'session-id',
      kind: 'guest',
      playerId: 'player-profile-id',
      token: { accessToken: 'access-token' },
      surface: 'player',
      createdAt: '2026-11-30T10:00:00.000Z',
    })
    mocks.getParticipantMatches.mockResolvedValue([{
      matchId: 'match-id',
      venueId: 'venue-id',
      tableId: 'table-id',
      gameTypeId: 'game-type-id',
      endedAt: '2026-11-30T11:00:00.000Z',
      durationSeconds: 120,
      side: 'RED',
      result: 'WIN',
      pointsFor: 5,
      pointsAgainst: 3,
      opponentDisplayName: 'Avversario',
    }])
    mocks.getMatchResult.mockResolvedValue({
      matchId: 'match-id',
      venueId: 'venue-id',
      tableId: 'table-id',
      gameTypeId: 'game-type-id',
      mode: 'INDIVIDUAL',
      pointsToWin: 5,
      reason: 'SCORE_REACHED',
      startedAt: '2026-11-30T10:58:00.000Z',
      endedAt: '2026-11-30T11:00:00.000Z',
      durationSeconds: 120,
      sides: [
        { side: 'RED', displayName: 'Io', score: 5 },
        { side: 'BLUE', displayName: 'Avversario', score: 3 },
      ],
      points: [],
      leadChanges: 1,
    })

    const user = userEvent.setup()
    renderWithProviders(
      <ThemeProvider><MemoryRouter><StatisticsView /></MemoryRouter></ThemeProvider>,
    )

    await user.click(await screen.findByRole('button', { name: /Avversario.*5 – 3/ }))

    expect(await screen.findByText('Dettaglio partita')).toBeInTheDocument()
    expect(mocks.getMatchResult).toHaveBeenCalledWith('match-id')
  })
})
