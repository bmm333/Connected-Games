import { act, cleanup, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type {
  MatchCompleted,
  MatchEventPublisher,
  MatchTimelineEntry,
} from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'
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
  points: [],
  sides: [
    { side: 'RED', participantId: 'player-red', displayName: 'Rossi', score: 2 },
    { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu', score: 1 },
  ],
}

function createStats(): StatsRepository {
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
    getParticipantMatches: vi.fn(),
    getMatchResult: vi.fn(),
    getVenueSummary: vi.fn(async () => ({
      venueId,
      matches: 4,
      totalPoints: 20,
      averageDurationSeconds: 300,
      byGameType: [],
    })),
  }
}

function createStorage(initial: readonly { match: MatchCompleted; timeline?: readonly MatchTimelineEntry[] }[] = []) {
  const values = new Map<string, unknown>()
  values.set(`PARTITA_KIOSK_MATCH_HISTORY_V1:${venueId}`, initial)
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
  matches = { getMatchTimeline: vi.fn(async () => timeline) },
}: {
  stats?: StatsRepository
  storage?: KeyValueStoreUseCases
  queryClient?: QueryClient
  initialEntry?: string
  matchEvents?: MatchEventPublisher
  matches?: { getMatchTimeline: (matchId: string) => Promise<readonly MatchTimelineEntry[] | undefined> }
} = {}) {
  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <StatisticsHistoryView
            matchEvents={matchEvents}
            matches={matches}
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

    expect(await screen.findByText('Statistiche aggregate del servizio')).toBeInTheDocument()
    expect(screen.getByText('20')).toBeInTheDocument()
    expect(screen.getAllByText('Rossi')).toHaveLength(2)
    expect(screen.getByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(stats.getLeaderboard).toHaveBeenCalledWith({ venueId, limit: 20 })
    expect(stats.getVenueSummary).toHaveBeenCalledWith(venueId)
  })

  it('shows cached statistics and history with the kiosk offline indicator', async () => {
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false })
    window.dispatchEvent(new Event('offline'))

    const queryClient = createQueryClient()
    queryClient.setQueryData(['stats', 'leaderboard', venueId], [{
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
    const { storage } = createStorage([{ match: completedMatch, timeline }])
    const stats = createStats()

    renderStatistics({ queryClient, stats, storage })

    expect(await screen.findByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(screen.getByText('Offline')).toBeInTheDocument()
    expect(screen.getByText('Cambi di vantaggio 1')).toBeInTheDocument()
    expect(stats.getLeaderboard).not.toHaveBeenCalled()
    expect(stats.getVenueSummary).not.toHaveBeenCalled()
  })

  it('stores the replay and refreshes stats when a matching completion event arrives', async () => {
    const stats = createStats()
    const { storage, values } = createStorage()
    const stream = createMatchEvents()
    const fetchReplay = vi.fn(async () => timeline)

    renderStatistics({
      matchEvents: stream.matchEvents,
      matches: { getMatchTimeline: fetchReplay },
      stats,
      storage,
    })

    await waitFor(() => {
      expect(stream.matchEvents.subscribeMatchCompleted).toHaveBeenCalledOnce()
    })
    stream.emit(completedMatch)

    expect(await screen.findByText('Cambi di vantaggio 1')).toBeInTheDocument()
    await waitFor(() => {
      expect(values.get(`PARTITA_KIOSK_MATCH_HISTORY_V1:${venueId}`)).toHaveLength(1)
      expect(stats.getLeaderboard).toHaveBeenCalledTimes(2)
      expect(stats.getVenueSummary).toHaveBeenCalledTimes(2)
    })
    expect(fetchReplay).toHaveBeenCalledWith(matchId)
  })
})
