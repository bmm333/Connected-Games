import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { MatchCompleted, MatchEventPublisher } from '@domain/simulator/MatchEvent'
import type {
  Tournament,
  TournamentMatch,
  TournamentRepository,
  TournamentStanding,
} from '@domain/tournament/TournamentRepository'
import { renderWithProviders, screen, waitFor } from '../../../test/test-utils'
import { TournamentsStandingsView } from './TournamentsStandingsView'

const venueId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const otherVenueId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13'
const tournamentId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f11'
const secondTournamentId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f12'

const inProgress: Tournament = {
  id: tournamentId,
  organizationId: 'organization-1',
  venueIds: [venueId, otherVenueId],
  gameTypeId: 'game-1',
  name: 'Coppa Arena',
  status: 'IN_PROGRESS',
  format: { type: 'ROUND_ROBIN', legs: 1 },
  scoring: { win: 3, draw: 1, loss: 0, tiebreakers: ['WINS'] },
  participantKind: 'PLAYER',
  squadSize: 1,
  minParticipants: 2,
  registeredCount: 2,
  currentRound: 2,
  createdAt: '2026-12-01T10:00:00.000Z',
}

const upcoming: Tournament = {
  ...inProgress,
  id: secondTournamentId,
  name: 'Torneo Invernale',
  status: 'REGISTRATION_OPEN',
  currentRound: undefined,
}

const standing: TournamentStanding = {
  rank: 1,
  participantId: 'participant-1',
  displayName: 'Ada',
  played: 2,
  wins: 2,
  draws: 0,
  losses: 0,
  points: 6,
  scoreFor: 10,
  scoreAgainst: 4,
}

const match: TournamentMatch = {
  id: 'match-1',
  tournamentId,
  round: 2,
  slot: 0,
  status: 'COMPLETED',
  sides: [
    { side: 'RED', participantId: 'participant-1', displayName: 'Ada' },
    { side: 'BLUE', participantId: 'participant-2', displayName: 'Bruno' },
  ],
  result: {
    source: 'MATCH',
    redScore: 5,
    blueScore: 2,
    completedAt: '2026-12-01T11:00:00.000Z',
  },
}

function createTournaments(overrides: Partial<TournamentRepository> = {}): TournamentRepository {
  return {
    listTournaments: vi.fn().mockResolvedValue([inProgress, upcoming]),
    getTournament: vi.fn().mockResolvedValue(inProgress),
    listRegistrations: vi.fn(),
    listMatches: vi.fn().mockResolvedValue([match]),
    getMatch: vi.fn(),
    getStandings: vi.fn().mockResolvedValue([standing]),
    createTournament: vi.fn(),
    updateTournament: vi.fn(),
    deleteTournament: vi.fn(),
    publishTournament: vi.fn(),
    startTournament: vi.fn(),
    cancelTournament: vi.fn(),
    registerParticipant: vi.fn(),
    updateRegistrationSeed: vi.fn(),
    withdrawRegistration: vi.fn(),
    setMatchResult: vi.fn(),
    putMatchOnTable: vi.fn(),
    freeMatchTable: vi.fn(),
    listRejectedResults: vi.fn(),
    ...overrides,
  }
}

function createMatchEvents() {
  let onCompleted: ((completed: MatchCompleted) => void) | undefined
  const matchEvents: MatchEventPublisher = {
    connect: vi.fn().mockResolvedValue(undefined),
    publish: vi.fn().mockResolvedValue(undefined),
    subscribeAck: vi.fn().mockResolvedValue(vi.fn()),
    subscribeMatchCompleted: vi.fn(async (handler) => {
      onCompleted = handler
      return vi.fn().mockResolvedValue(undefined)
    }),
    subscribeConnectionState: vi.fn(() => vi.fn()),
  }
  return {
    matchEvents,
    emitMatchCompleted(completed: MatchCompleted) {
      onCompleted?.(completed)
    },
  }
}

function renderTournaments(
  repository: TournamentRepository,
  matchEvents: MatchEventPublisher,
) {
  return renderWithProviders(
    <MemoryRouter initialEntries={[`/tournaments?venueId=${venueId}`]}>
      <TournamentsStandingsView tournaments={repository} matchEvents={matchEvents} />
    </MemoryRouter>,
  )
}

describe('TournamentsStandingsView', () => {
  it('loads the venue tournaments, standings and round matches', async () => {
    const repository = createTournaments()
    const { matchEvents } = createMatchEvents()

    renderTournaments(repository, matchEvents)

    expect(await screen.findByText('Coppa Arena')).toBeInTheDocument()
    expect(screen.getByText('Ada')).toBeInTheDocument()
    expect(screen.getByText('6')).toBeInTheDocument()
    expect(screen.getByText('Turno 2')).toBeInTheDocument()
    expect(screen.getByText('5 – 2')).toBeInTheDocument()
    expect(repository.listTournaments).toHaveBeenCalledWith({ venueId, limit: 100 })
    expect(repository.listTournaments).toHaveBeenCalledOnce()
    expect(repository.getStandings).toHaveBeenCalledWith(tournamentId)
    expect(repository.listMatches).toHaveBeenCalledWith(tournamentId, { limit: 100 })
  })

  it('shows a bye as a passed round, not as a 0–0 match', async () => {
    const repository = createTournaments({
      listMatches: vi.fn().mockResolvedValue([{
        ...match,
        sides: [match.sides[0], { side: 'BLUE' }],
        result: { source: 'BYE', winnerSide: 'RED', redScore: 0, blueScore: 0, completedAt: '2026-12-01T11:00:00.000Z' },
      }]),
    })

    renderTournaments(repository, createMatchEvents().matchEvents)

    expect(await screen.findByText('Passa il turno')).toBeInTheDocument()
    expect(screen.queryByText('0 – 0')).not.toBeInTheDocument()
  })

  it('loads the newly selected tournament and shows an empty state when none are available', async () => {
    const repository = createTournaments({
      getTournament: vi.fn().mockImplementation(async (id: string) => ({
        ...upcoming,
        id,
      })),
      getStandings: vi.fn().mockImplementation(async (id: string) =>
        id === secondTournamentId ? [] : [standing],
      ),
      listMatches: vi.fn().mockResolvedValue([]),
    })
    const { matchEvents } = createMatchEvents()
    const { user } = renderTournaments(repository, matchEvents)

    await screen.findByText('Coppa Arena')
    await user.selectOptions(screen.getByLabelText('Seleziona torneo'), secondTournamentId)
    expect(await screen.findByText('Torneo Invernale')).toBeInTheDocument()
    expect(screen.getByText('La classifica sarà disponibile all’inizio del torneo.'))
      .toBeInTheDocument()

    const emptyRepository = createTournaments({
      listTournaments: vi.fn().mockResolvedValue([]),
    })
    const emptyEvents = createMatchEvents()
    renderTournaments(emptyRepository, emptyEvents.matchEvents)
    expect(await screen.findByText('Nessun torneo attivo o concluso per questo locale.'))
      .toBeInTheDocument()
  })

  it('shows cached tournament data and the kiosk offline indicator when requests fail offline', async () => {
    const cacheKey = `connected-games:kiosk-tournaments:v1:${venueId}`
    window.localStorage.setItem(cacheKey, JSON.stringify({
      version: 1,
      tournaments: [inProgress],
      snapshots: {
        [tournamentId]: { tournament: inProgress, standings: [standing], matches: [match] },
      },
      selectedTournamentId: tournamentId,
    }))
    const originalOnline = navigator.onLine
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false })
    const repository = createTournaments({
      listTournaments: vi.fn().mockRejectedValue(new Error('offline')),
      getTournament: vi.fn().mockRejectedValue(new Error('offline')),
      getStandings: vi.fn().mockRejectedValue(new Error('offline')),
      listMatches: vi.fn().mockRejectedValue(new Error('offline')),
    })
    const { matchEvents } = createMatchEvents()

    try {
      renderTournaments(repository, matchEvents)
      expect(await screen.findByText('Ada')).toBeInTheDocument()
      expect(screen.getByRole('status')).toHaveTextContent('Offline · dati salvati')
    } finally {
      Object.defineProperty(navigator, 'onLine', {
        configurable: true,
        value: originalOnline,
      })
      window.dispatchEvent(new Event(originalOnline ? 'online' : 'offline'))
      window.localStorage.removeItem(cacheKey)
    }
  })

  it('refreshes standings and matches after a completed match for the current venue', async () => {
    const updatedStanding = { ...standing, played: 3, wins: 3, points: 9 }
    const repository = createTournaments({
      getStandings: vi.fn()
        .mockResolvedValueOnce([standing])
        .mockResolvedValue([updatedStanding]),
      listMatches: vi.fn()
        .mockResolvedValueOnce([match])
        .mockResolvedValue([{ ...match, round: 3 }]),
    })
    const stream = createMatchEvents()
    renderTournaments(repository, stream.matchEvents)

    expect(await screen.findByText('6')).toBeInTheDocument()
    await waitFor(() => expect(stream.matchEvents.subscribeMatchCompleted).toHaveBeenCalledOnce())
    stream.emitMatchCompleted(completedMatch())

    expect(await screen.findByText('9')).toBeInTheDocument()
    expect(await screen.findByText('Turno 3')).toBeInTheDocument()
    expect(repository.getStandings).toHaveBeenCalledTimes(2)
    expect(repository.listMatches).toHaveBeenCalledTimes(2)
  })

  it('refreshes after a tournament match completed at another venue of the tournament', async () => {
    const updatedStanding = { ...standing, played: 3, wins: 3, points: 9 }
    const repository = createTournaments({
      getStandings: vi.fn()
        .mockResolvedValueOnce([standing])
        .mockResolvedValue([updatedStanding]),
    })
    const stream = createMatchEvents()
    renderTournaments(repository, stream.matchEvents)

    expect(await screen.findByText('6')).toBeInTheDocument()
    await waitFor(() => expect(stream.matchEvents.subscribeMatchCompleted).toHaveBeenCalledOnce())
    stream.emitMatchCompleted(completedMatch({ venueId: otherVenueId }))

    expect(await screen.findByText('9')).toBeInTheDocument()
    expect(repository.getStandings).toHaveBeenCalledTimes(2)
  })

  it('ignores a friendly match completed at another venue', async () => {
    const repository = createTournaments()
    const stream = createMatchEvents()
    renderTournaments(repository, stream.matchEvents)

    expect(await screen.findByText('6')).toBeInTheDocument()
    await waitFor(() => expect(stream.matchEvents.subscribeMatchCompleted).toHaveBeenCalledOnce())
    stream.emitMatchCompleted(completedMatch({
      venueId: otherVenueId,
      tournamentMatchId: undefined,
    }))

    await new Promise((resolve) => setTimeout(resolve, 20))
    expect(repository.getStandings).toHaveBeenCalledOnce()
    expect(repository.listTournaments).toHaveBeenCalledOnce()
  })
})

function completedMatch(overrides: Partial<MatchCompleted> = {}): MatchCompleted {
  return {
    eventId: 'event-1',
    tenantId: 'tenant-1',
    venueId,
    tableId: 'table-1',
    matchId: 'match-2',
    gameTypeId: 'game-1',
    tournamentMatchId: 'tournament-match-1',
    mode: 'INDIVIDUAL',
    pointsToWin: 5,
    startedAt: '2026-12-01T11:00:00.000Z',
    endedAt: '2026-12-01T11:05:00.000Z',
    reason: 'SCORE_REACHED',
    winnerSide: 'RED',
    sides: [
      { side: 'RED', participantId: 'participant-1', displayName: 'Ada', score: 5 },
      { side: 'BLUE', participantId: 'participant-2', displayName: 'Bruno', score: 2 },
    ],
    points: [],
    ...overrides,
  }
}
