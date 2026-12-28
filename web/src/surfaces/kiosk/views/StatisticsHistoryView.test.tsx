import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type {
  MatchCompleted,
  MatchEventPublisher,
  MatchTimelineEntry,
} from '@domain/simulator'
import type {
  MatchResult,
  ParticipantMatch,
  StatsRepository,
} from '@domain/stats/StatsRepository'
import type { KeyValueStoreUseCases } from '@use-cases/storage/CreateKeyValueStoreUseCases'
import { ThemeProvider } from '@ui'
import { StatisticsHistoryView } from './StatisticsHistoryView'

const venueId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const matchId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f11'
const timeline: readonly MatchTimelineEntry[] = [
  { seq: 1, type: 'GoalScored', occurredAt: '2026-12-01T10:01:00Z', side: 'BLUE' },
  { seq: 2, type: 'GoalScored', occurredAt: '2026-12-01T10:02:00Z', side: 'RED' },
  { seq: 3, type: 'GoalScored', occurredAt: '2026-12-01T10:03:00Z', side: 'RED' },
  { seq: 4, type: 'MatchEnded', occurredAt: '2026-12-01T10:05:00Z' },
]

const completedMatch: MatchCompleted = {
  eventId: matchId,
  tenantId: 'venue-org',
  venueId,
  tableId: venueId,
  matchId,
  gameTypeId: venueId,
  mode: 'INDIVIDUAL',
  pointsToWin: 5,
  startedAt: '2026-12-01T10:00:00Z',
  endedAt: '2026-12-01T10:05:00Z',
  reason: 'SCORE_REACHED',
  winnerSide: 'RED',
  points: [
    { seq: 1, side: 'BLUE', occurredAt: '2026-12-01T10:01:00Z' },
    { seq: 2, side: 'RED', occurredAt: '2026-12-01T10:02:00Z' },
    { seq: 3, side: 'RED', occurredAt: '2026-12-01T10:03:00Z' },
  ],
  sides: [
    { side: 'RED', participantId: 'player-red', displayName: 'Rossi', score: 2 },
    { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu', score: 1 },
  ],
}

const pastParticipantMatch: ParticipantMatch = {
  matchId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f12',
  venueId,
  tableId: venueId,
  gameTypeId: venueId,
  endedAt: '2026-11-30T10:05:00Z',
  durationSeconds: 240,
  side: 'RED',
  result: 'WIN',
  pointsFor: 4,
  pointsAgainst: 3,
  opponentParticipantId: 'player-blue',
  opponentDisplayName: 'Blu',
}

const pastMatchResult: MatchResult = {
  matchId: pastParticipantMatch.matchId,
  venueId,
  tableId: venueId,
  gameTypeId: venueId,
  mode: 'INDIVIDUAL',
  pointsToWin: 5,
  reason: 'SCORE_REACHED',
  winnerSide: 'RED',
  startedAt: '2026-11-30T10:01:00Z',
  endedAt: pastParticipantMatch.endedAt,
  durationSeconds: 240,
  sides: [
    { side: 'RED', participantId: 'player-red', displayName: 'Rossi', score: 4 },
    { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu', score: 3 },
  ],
  points: [
    { seq: 1, side: 'RED', occurredAt: '2026-11-30T10:02:00Z', redScore: 1, blueScore: 0 },
    { seq: 2, side: 'BLUE', occurredAt: '2026-11-30T10:03:00Z', redScore: 1, blueScore: 1 },
  ],
  leadChanges: 1,
  longestStreak: { side: 'BLUE', length: 1 },
}

function createStats({
  participantMatches = [],
  matchResult,
  participantMatchesError,
}: {
  participantMatches?: readonly ParticipantMatch[]
  matchResult?: MatchResult
  participantMatchesError?: Error
} = {}): StatsRepository {
  return {
    getLeaderboard: vi.fn(async () => [{
      rank: 1,
      participantId: 'player-red',
      displayName: 'Rossi',
      matches: 4,
      wins: 3,
      losses: 1,
      draws: 0,
      pointsFor: 12,
      pointsAgainst: 8,
    }]),
    getParticipantSummary: vi.fn(),
    getParticipantMatches: vi.fn(async () => {
      if (participantMatchesError) throw participantMatchesError
      return participantMatches
    }),
    getMatchResult: vi.fn(async () => matchResult),
    getVenueSummary: vi.fn(async () => ({
      venueId,
      matches: 4,
      totalPoints: 20,
      averageDurationSeconds: 300,
      byGameType: [],
    })),
  }
}

function createStorage(
  initial: readonly { match: MatchCompleted; timeline?: readonly MatchTimelineEntry[] }[] = [],
  participantEntries: readonly {
    participantId: string
    participantDisplayName?: string
    match: ParticipantMatch
  }[] = [],
) {
  const values = new Map<string, unknown>()
  values.set(`PARTITA_KIOSK_MATCH_HISTORY_V1:${venueId}`, initial)
  if (participantEntries.length) {
    values.set(`PARTITA_KIOSK_PARTICIPANT_HISTORY_V1:${venueId}`, {
      entries: participantEntries,
      updatedAt: '2026-12-01T10:00:00Z',
    })
  }
  const storage: KeyValueStoreUseCases = {
    async load<T>(key: string) {
      return values.get(key) as T | undefined
    },
    async save<T>(key: string, value: T) {
      values.set(key, value)
    },
    async remove(key: string) {
      values.delete(key)
    },
  }
  return { storage, values }
}

function createMatchEvents() {
  let onCompleted: ((match: MatchCompleted) => void) | undefined
  const matchEvents: MatchEventPublisher = {
    connect: vi.fn(async () => undefined),
    publish: vi.fn(async () => undefined),
    subscribeAck: vi.fn(async () => async () => undefined),
    subscribeMatchCompleted: vi.fn(async (listener) => {
      onCompleted = listener
      return async () => undefined
    }),
    subscribeConnectionState: vi.fn((listener) => {
      listener('connected')
      return vi.fn()
    }),
  }
  return {
    matchEvents,
    emit(match: MatchCompleted) {
      act(() => onCompleted?.(match))
    },
  }
}

function createQueryClient() {
  return new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  })
}

function renderStatistics({
  stats = createStats(),
  storage = createStorage().storage,
  queryClient = createQueryClient(),
  initialEntry = `/statistics?venueId=${venueId}`,
  matchEvents = createMatchEvents().matchEvents,
}: {
  stats?: StatsRepository
  storage?: KeyValueStoreUseCases
  queryClient?: QueryClient
  initialEntry?: string
  matchEvents?: MatchEventPublisher
} = {}) {
  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <StatisticsHistoryView
            matchEvents={matchEvents}
            stats={stats}
            storage={storage}
          />
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('StatisticsHistoryView', () => {
  const originalOnline = navigator.onLine

  afterEach(() => {
    cleanup()
    Object.defineProperty(navigator, 'onLine', {
      configurable: true,
      value: originalOnline,
    })
  })

  it('renders venue statistics, leaderboard, and locally stored replay entries', async () => {
    const stats = createStats()
    const { storage } = createStorage([{ match: completedMatch, timeline }])

    renderStatistics({ stats, storage })

    expect(await screen.findByText('Tutte le partite del locale')).toBeInTheDocument()
    expect(screen.getByText('20')).toBeInTheDocument()
    expect(screen.getAllByText('Rossi')).toHaveLength(2)
    expect(screen.getByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(stats.getLeaderboard).toHaveBeenCalledWith({ venueId, limit: 100 })
    expect(stats.getVenueSummary).toHaveBeenCalledWith(venueId)
  })

  it('shows a match cancelled at 0–0 as cancelled, not as a draw', async () => {
    const { storage } = createStorage([{
      match: {
        ...completedMatch,
        reason: 'CANCELLED',
        winnerSide: undefined,
        sides: completedMatch.sides.map((side) => ({ ...side, score: 0 })),
        points: [],
      },
      timeline: [],
    }])

    renderStatistics({ storage })

    const card = (await screen.findByRole('heading', { name: /0–0/ })).closest('article') as HTMLElement
    expect(within(card).getByText('Annullata')).toBeInTheDocument()
    expect(within(card).queryByText(/Pareggio/)).not.toBeInTheDocument()
  })

  it('loads historical participant matches and fetches a selected match replay', async () => {
    const stats = createStats({
      participantMatches: [pastParticipantMatch],
      matchResult: pastMatchResult,
    })
    renderStatistics({ stats })

    const pastMatchTitle = await screen.findByRole('heading', { name: /Rossi.*Blu/ })
    const pastMatchCard = pastMatchTitle.closest('article')
    expect(pastMatchCard).not.toBeNull()
    fireEvent.click(within(pastMatchCard as HTMLElement).getByRole('button', {
      name: 'Vedi i gol',
    }))

    expect(await screen.findByText('Gol di Rossi')).toBeInTheDocument()
    expect(within(pastMatchCard as HTMLElement).getByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(stats.getParticipantMatches).toHaveBeenCalledWith('player-red', {
      venueId,
      limit: 100,
      offset: 0,
    })
    expect(stats.getMatchResult).toHaveBeenCalledWith(pastParticipantMatch.matchId)
  })

  it('shows cached statistics and history with the kiosk offline indicator', async () => {
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false })
    window.dispatchEvent(new Event('offline'))

    const queryClient = createQueryClient()
    queryClient.setQueryData(['stats', 'leaderboard', venueId, 100], [{
      rank: 1,
      participantId: 'player-red',
      displayName: 'Rossi',
      matches: 4,
      wins: 3,
      losses: 1,
      draws: 0,
      pointsFor: 12,
      pointsAgainst: 8,
    }])
    queryClient.setQueryData(['stats', 'venue-summary', venueId], {
      venueId,
      matches: 4,
      totalPoints: 20,
      averageDurationSeconds: 300,
      byGameType: [],
    })
    const { storage } = createStorage(
      [{ match: completedMatch, timeline }],
      [{
        participantId: 'player-red',
        participantDisplayName: 'Rossi',
        match: pastParticipantMatch,
      }],
    )
    const stats = createStats({ participantMatchesError: new Error('offline') })

    renderStatistics({ queryClient, stats, storage })

    expect(await screen.findByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(screen.getByText('Offline')).toBeInTheDocument()
    expect(screen.getByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(screen.getAllByText('Vince Rossi')).toHaveLength(2)
    expect(screen.getByRole('alert')).toHaveTextContent('Impossibile aggiornare lo storico')
    expect(stats.getLeaderboard).not.toHaveBeenCalled()
    expect(stats.getVenueSummary).not.toHaveBeenCalled()
  })

  it('stores the replay and refreshes stats when a matching completion event arrives', async () => {
    const stats = createStats()
    const { storage, values } = createStorage()
    const stream = createMatchEvents()

    renderStatistics({
      matchEvents: stream.matchEvents,
      stats,
      storage,
    })

    await waitFor(() => {
      expect(stream.matchEvents.subscribeMatchCompleted).toHaveBeenCalledOnce()
    })
    await waitFor(() => {
      expect(stats.getParticipantMatches).toHaveBeenCalledOnce()
    })
    const participantHistoryCallsAfterOpen = vi.mocked(stats.getParticipantMatches).mock.calls.length
    stream.emit(completedMatch)

    expect(await screen.findByText('Cambi di vantaggio 1')).toBeInTheDocument()
    await waitFor(() => {
      expect(values.get(`PARTITA_KIOSK_MATCH_HISTORY_V1:${venueId}`)).toHaveLength(1)
      expect(stats.getLeaderboard).toHaveBeenCalledTimes(2)
      expect(stats.getVenueSummary).toHaveBeenCalledTimes(2)
    })
    expect(stats.getParticipantMatches).toHaveBeenCalledTimes(participantHistoryCallsAfterOpen)
  })
})
