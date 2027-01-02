import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { GameType, Table, Venue, VenueSummary } from '@domain/catalog/TableLookup'
import type { DeviceRepository, PairedDevice } from '@domain/monitoring/DeviceRepository'
import type {
  HubState,
  MonitoringRepository,
  TableActivity,
} from '@domain/monitoring/MonitoringRepository'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type {
  Tournament,
  TournamentMatch,
  TournamentManualResult,
  TournamentRegistration,
  TournamentRepository,
} from '@domain/tournament/TournamentRepository'
import { createUuidV7 } from '@domain/simulator'
import type {
  Match,
  MatchCompleted,
  MatchEventEnvelope,
  MatchEventPublisher,
  MatchSide,
  MatchTimelineEntry,
  MqttConnectionStatus,
  CommunicationServices,
} from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'

const venue: Venue = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10',
  name: 'Arena Demo',
  city: 'Milano',
  type: 'PUBLIC',
  address: 'Via Demo 1',
  organizationId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f11',
}

const gameType: GameType = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f12',
  name: 'Calciobalilla',
  mode: 'INDIVIDUAL',
  participantsPerSide: 1,
  pointsToWin: 10,
}

const table: Table = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13',
  venueId: venue.id,
  name: 'Tavolo Demo',
  code: 'DEMO01',
  gameTypeId: gameType.id,
  status: 'FREE',
}

// As in the seed of the catalog: "occupied" for good, although nobody plays on it.
const idleTable: Table = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f16',
  venueId: venue.id,
  name: 'Tavolo 2',
  code: 'demo-t2',
  gameTypeId: gameType.id,
  status: 'OCCUPIED',
}

const demoMatch: Match = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f14',
  tableId: table.id,
  venueId: venue.id,
  gameTypeId: gameType.id,
  status: 'IN_PROGRESS',
  mode: gameType.mode,
  pointsToWin: gameType.pointsToWin,
  sides: [
    { side: 'RED', displayName: 'Rossi', score: 7 },
    { side: 'BLUE', displayName: 'Blu', score: 5 },
  ],
  startedAt: '2026-11-25T18:00:00.000Z',
}

// The goals of the demo match, one every 40 seconds: they add up to its score.
const demoTimeline: MatchTimelineEntry[] = [
  { seq: 1, type: 'MatchStarted', occurredAt: demoMatch.startedAt },
  ...(['RED', 'BLUE', 'RED', 'RED', 'BLUE', 'BLUE', 'RED', 'BLUE', 'RED', 'RED', 'BLUE', 'RED'] as const)
    .map((side, index): MatchTimelineEntry => ({
      seq: index + 2,
      type: 'GoalScored',
      side,
      occurredAt: new Date(Date.parse(demoMatch.startedAt) + (index + 1) * 40_000).toISOString(),
    })),
]

function createMockCatalog(): SimulatorCatalogRepository {
  const venueSummary: VenueSummary = {
    id: venue.id,
    name: venue.name,
    city: venue.city,
    type: venue.type,
  }
  return {
    async resolveTableByCode(code) {
      // Exactly, as the catalog service does.
      const found = [table, idleTable].find((item) => item.code === code)
      if (!found) throw new Error('Table code was not found in the mock catalog')
      return { table: found, venue: venueSummary, gameType }
    },
    async listVenues() {
      return [venueSummary]
    },
    async getVenue(venueId) {
      if (venueId !== venue.id) throw new Error('Venue was not found in the mock catalog')
      return venue
    },
    async listTables(venueId) {
      if (venueId !== venue.id) throw new Error('Venue was not found in the mock catalog')
      return [table, idleTable]
    },
    async listGameTypes() {
      return [gameType]
    },
  }
}

function createMockMatchServices(): CommunicationServices['matches'] & {
  applyEvent(event: MatchEventEnvelope): void
  subscribeCompleted(listener: (match: MatchCompleted) => void): () => void
  listActivity(venueId: string): readonly TableActivity[]
} {
  const matches = new Map<string, Match>([[demoMatch.tableId, demoMatch]])
  const lastEvents = new Map<string, { venueId: string; lastEventAt: string }>([[
    demoMatch.tableId,
    { venueId: demoMatch.venueId, lastEventAt: demoTimeline[demoTimeline.length - 1].occurredAt },
  ]])
  const listeners = new Map<string, Set<(match: Match) => void>>()
  const completedListeners = new Set<(match: MatchCompleted) => void>()
  const pointsByTable = new Map<string, MatchCompleted['points'][number][]>()
  const timelinesByMatchId = new Map<string, MatchTimelineEntry[]>([[demoMatch.id, demoTimeline]])

  function emit(tableId: string, match: Match) {
    matches.set(tableId, match)
    listeners.get(tableId)?.forEach((listener) => listener(match))
  }

  return {
    async getCurrentMatch(tableId) {
      return matches.get(tableId)
    },
    async getMatch(matchId) {
      return [...matches.values()].find((match) => match.id === matchId)
    },
    async getMatchTimeline(matchId) {
      if (![...matches.values()].some((match) => match.id === matchId)) return undefined
      return [...(timelinesByMatchId.get(matchId) ?? [])]
    },
    subscribe(tableId, onMatch, onStatus) {
      const callbacks = listeners.get(tableId) ?? new Set<(match: Match) => void>()
      callbacks.add(onMatch)
      listeners.set(tableId, callbacks)
      onStatus('connecting')
      queueMicrotask(() => {
        if (!callbacks.has(onMatch)) return
        onStatus('connected')
        const current = matches.get(tableId)
        if (current) onMatch(current)
      })
      return () => {
        callbacks.delete(onMatch)
        if (callbacks.size === 0) listeners.delete(tableId)
        onStatus('disconnected')
      }
    },
    applyEvent(event) {
      lastEvents.set(event.tableId, { venueId: event.venueId, lastEventAt: event.occurredAt })
      const previous = matches.get(event.tableId)
      if (event.type === 'MatchStarted') {
        pointsByTable.set(event.tableId, [])
        timelinesByMatchId.set(event.matchId, [{
          seq: event.seq,
          type: 'MatchStarted',
          occurredAt: event.occurredAt,
        }])
        const sides = Array.isArray(event.payload.sides)
          ? event.payload.sides.map((side) => {
            const sideData = side as { side: MatchSide; displayName?: string; participantId?: string }
            return { ...sideData, score: 0 }
          })
          : []
        emit(event.tableId, {
          id: event.matchId,
          tableId: event.tableId,
          venueId: event.venueId,
          gameTypeId: String(event.payload.gameTypeId),
          ...(typeof event.payload.tournamentMatchId === 'string'
            ? { tournamentMatchId: event.payload.tournamentMatchId }
            : {}),
          status: 'IN_PROGRESS',
          mode: event.payload.mode === 'TEAM' ? 'TEAM' : 'INDIVIDUAL',
          pointsToWin: Number(event.payload.pointsToWin),
          sides,
          startedAt: event.occurredAt,
        })
      } else if (previous && event.type === 'GoalScored') {
        const scoredSide = event.payload.side
        if (scoredSide !== 'RED' && scoredSide !== 'BLUE') return
        const sides = previous.sides.map((side) => ({
          ...side,
          score: side.score + (side.side === scoredSide ? 1 : 0),
        }))
        const points = pointsByTable.get(event.tableId) ?? []
        points.push({ seq: points.length + 1, side: scoredSide, occurredAt: event.occurredAt })
        pointsByTable.set(event.tableId, points)
        const timeline = timelinesByMatchId.get(event.matchId) ?? []
        timeline.push({
          seq: event.seq,
          type: 'GoalScored',
          occurredAt: event.occurredAt,
          side: scoredSide,
        })
        timelinesByMatchId.set(event.matchId, timeline)
        emit(event.tableId, { ...previous, sides })
      } else if (previous && event.type === 'MatchEnded') {
        const reason = event.payload.reason
        const winnerSide = event.payload.winnerSide
        const finalMatch: Match = {
          ...previous,
          status: reason === 'CANCELLED' ? 'CANCELLED' : 'COMPLETED',
          ...(winnerSide === 'RED' || winnerSide === 'BLUE' ? { winnerSide } : {}),
          endedAt: event.occurredAt,
        }
        const timeline = timelinesByMatchId.get(event.matchId) ?? []
        timeline.push({
          seq: event.seq,
          type: 'MatchEnded',
          occurredAt: event.occurredAt,
        })
        timelinesByMatchId.set(event.matchId, timeline)
        emit(event.tableId, finalMatch)
        const completed: MatchCompleted = {
          eventId: event.eventId,
          tenantId: event.tenantId,
          venueId: event.venueId,
          tableId: event.tableId,
          matchId: event.matchId,
          gameTypeId: previous.gameTypeId,
          ...(previous.tournamentMatchId
            ? { tournamentMatchId: previous.tournamentMatchId }
            : {}),
          mode: previous.mode,
          pointsToWin: previous.pointsToWin,
          startedAt: previous.startedAt,
          endedAt: event.occurredAt,
          reason: reason === 'SCORE_REACHED' || reason === 'TIME_EXPIRED'
            ? reason
            : 'CANCELLED',
          ...(winnerSide === 'RED' || winnerSide === 'BLUE' ? { winnerSide } : {}),
          sides: finalMatch.sides,
          points: [...(pointsByTable.get(event.tableId) ?? [])],
        }
        completedListeners.forEach((listener) => listener(completed))
      }
    },
    subscribeCompleted(listener) {
      completedListeners.add(listener)
      return () => completedListeners.delete(listener)
    },
    listActivity(venueId) {
      return [...lastEvents.entries()]
        .filter(([, activity]) => activity.venueId === venueId)
        .map(([tableId, activity]): TableActivity => {
          const match = matches.get(tableId)
          return {
            tableId,
            lastEventAt: activity.lastEventAt,
            ...(match?.status === 'IN_PROGRESS' ? { currentMatchId: match.id } : {}),
          }
        })
        .sort((left, right) => right.lastEventAt.localeCompare(left.lastEventAt))
    },
  }
}

function createMockMatchEvents(
  matches: ReturnType<typeof createMockMatchServices>,
): MatchEventPublisher {
  let connectionStatus: MqttConnectionStatus = 'offline'
  const connectionListeners = new Set<(status: MqttConnectionStatus) => void>()
  const ackListeners = new Map<string, Set<(payload: unknown) => void>>()
  const emitConnection = (status: MqttConnectionStatus) => {
    connectionStatus = status
    connectionListeners.forEach((listener) => listener(status))
  }

  return {
    async connect() {
      emitConnection('connecting')
      await Promise.resolve()
      emitConnection('connected')
    },
    async publish(topic, event) {
      const expectedTopic = communicationRoutes.mqttMatchEvents(
        event.venueId,
        event.tableId,
        event.matchId,
      )
      if (topic !== expectedTopic) throw new Error('Mock MQTT topic does not match the event identifiers')
      matches.applyEvent(event)
      const listeners = ackListeners.get(event.venueId)
      listeners?.forEach((listener) => listener({
        venueId: event.venueId,
        acknowledged: [event.eventId],
        processedAt: new Date().toISOString(),
      }))
    },
    async subscribeAck(venueId, onAck) {
      const listeners = ackListeners.get(venueId) ?? new Set<(payload: unknown) => void>()
      listeners.add(onAck)
      ackListeners.set(venueId, listeners)
      return async () => {
        listeners.delete(onAck)
        if (listeners.size === 0) ackListeners.delete(venueId)
      }
    },
    async subscribeMatchCompleted(onMatch) {
      const unsubscribe = matches.subscribeCompleted(onMatch)
      return async () => unsubscribe()
    },
    subscribeConnectionState(onState) {
      connectionListeners.add(onState)
      onState(connectionStatus)
      return () => connectionListeners.delete(onState)
    },
  }
}

// The venue summary is computed from the matches completed on the mock match service, so a match
// played with the console simulator shows up in the statistics. The other reads stay empty.
function createMockStats(
  matches: ReturnType<typeof createMockMatchServices>,
): StatsRepository {
  const completed: MatchCompleted[] = []
  matches.subscribeCompleted((match) => {
    if (match.reason !== 'CANCELLED') completed.push(match)
  })
  const durationSeconds = (match: MatchCompleted) =>
    Math.max(0, Math.round((Date.parse(match.endedAt) - Date.parse(match.startedAt)) / 1000))
  const totalPoints = (match: MatchCompleted) =>
    match.sides.reduce((sum, side) => sum + side.score, 0)
  const summarize = (items: readonly MatchCompleted[]) => ({
    matches: items.length,
    totalPoints: items.reduce((sum, match) => sum + totalPoints(match), 0),
    averageDurationSeconds: Math.round(
      items.reduce((sum, match) => sum + durationSeconds(match), 0) / items.length,
    ),
  })

  return {
    async getVenueSummary(venueId, params = {}) {
      const items = completed.filter((match) =>
        match.venueId === venueId &&
        (!params.gameTypeId || match.gameTypeId === params.gameTypeId))
      if (items.length === 0) return undefined
      const gameTypeIds = [...new Set(items.map((match) => match.gameTypeId))]
      return {
        venueId,
        ...summarize(items),
        lastMatchAt: items.map((match) => match.endedAt).sort().at(-1),
        byGameType: gameTypeIds.map((gameTypeId) => ({
          gameTypeId,
          ...summarize(items.filter((match) => match.gameTypeId === gameTypeId)),
        })),
      }
    },
    async getLeaderboard() {
      return []
    },
    async getParticipantSummary() {
      return undefined
    },
    async getParticipantMatches() {
      return []
    },
    async getMatchResult() {
      return undefined
    },
  }
}

function createMockMonitoring(
  matches: ReturnType<typeof createMockMatchServices>,
): MonitoringRepository {
  const onlineSince = new Date().toISOString()
  const hubState = (): HubState => ({
    venueId: venue.id,
    online: true,
    since: onlineSince,
    lastStatusAt: new Date().toISOString(),
    version: 'mock',
    tables: [table.id, idleTable.id],
    pendingEvents: 0,
    localBroker: true,
  })

  return {
    async getVenueHub(venueId) {
      return venueId === venue.id ? hubState() : undefined
    },
    async listTablesActivity(venueId) {
      return matches.listActivity(venueId)
    },
    async listHubs() {
      return [hubState()]
    },
  }
}

function createMockDevices(): DeviceRepository {
  const pairedAt = new Date().toISOString()
  const screen: PairedDevice = {
    id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f17',
    venueId: venue.id,
    tableId: table.id,
    surface: 'KIOSK',
    pairedAt,
    lastSeenAt: pairedAt,
  }
  const devices = new Map<string, PairedDevice>([[screen.id, screen]])

  return {
    async listVenueDevices(venueId) {
      return [...devices.values()]
        .filter((device) => device.venueId === venueId)
        .sort((left, right) => right.lastSeenAt.localeCompare(left.lastSeenAt))
    },
    async unpairDevice(deviceId) {
      devices.delete(deviceId)
    },
  }
}

function createMockTournaments(): TournamentRepository {
  const tournaments = new Map<string, Tournament>()
  const registrations = new Map<string, TournamentRegistration[]>()
  const matches = new Map<string, TournamentMatch[]>()

  return {
    async listTournaments(filters = {}) {
      return [...tournaments.values()].filter((tournament) =>
        (!filters.status || tournament.status === filters.status) &&
        (!filters.gameTypeId || tournament.gameTypeId === filters.gameTypeId) &&
        (!filters.venueId || tournament.venueIds.includes(filters.venueId)) &&
        (!filters.organizationId || tournament.organizationId === filters.organizationId),
      ).slice(filters.offset ?? 0, (filters.offset ?? 0) + (filters.limit ?? 20))
    },
    async getTournament(tournamentId) {
      return tournaments.get(tournamentId)
    },
    async listRegistrations(tournamentId, pagination = {}) {
      const items = registrations.get(tournamentId) ?? []
      return items.slice(pagination.offset ?? 0, (pagination.offset ?? 0) + (pagination.limit ?? 20))
    },
    async listMatches(tournamentId, filters = {}) {
      const items = matches.get(tournamentId) ?? []
      return items.filter((match) =>
        (!filters.round || match.round === filters.round) &&
        (!filters.status || match.status === filters.status) &&
        (!filters.participantId || match.sides.some((side) =>
          side.participantId === filters.participantId)) &&
        (!filters.venueId || match.table?.venueId === filters.venueId),
      ).slice(filters.offset ?? 0, (filters.offset ?? 0) + (filters.limit ?? 100))
    },
    async getMatch(tournamentId, matchId) {
      return matches.get(tournamentId)?.find((match) => match.id === matchId)
    },
    async getStandings(tournamentId) {
      const tournament = tournaments.get(tournamentId)
      if (!tournament || tournament.format.type !== 'ROUND_ROBIN') return []

      const totals = new Map<string, {
        participantId: string
        displayName: string
        played: number
        wins: number
        draws: number
        losses: number
        points: number
        scoreFor: number
        scoreAgainst: number
      }>()
      for (const registration of registrations.get(tournamentId) ?? []) {
        totals.set(registration.participantId, {
          participantId: registration.participantId,
          displayName: registration.displayName,
          played: 0,
          wins: 0,
          draws: 0,
          losses: 0,
          points: 0,
          scoreFor: 0,
          scoreAgainst: 0,
        })
      }

      for (const match of matches.get(tournamentId) ?? []) {
        const result = match.result
        if (!result) continue
        const redSide = match.sides.find((side) => side.side === 'RED')
        const blueSide = match.sides.find((side) => side.side === 'BLUE')
        const red = redSide && totals.get(redSide.participantId ?? '')
        const blue = blueSide && totals.get(blueSide.participantId ?? '')
        if (!red || !blue) continue

        red.played += 1
        blue.played += 1
        red.scoreFor += result.redScore
        red.scoreAgainst += result.blueScore
        blue.scoreFor += result.blueScore
        blue.scoreAgainst += result.redScore

        if (result.winnerSide === undefined && result.redScore === result.blueScore) {
          red.draws += 1
          blue.draws += 1
          red.points += tournament.scoring.draw
          blue.points += tournament.scoring.draw
        } else {
          const winner = result.winnerSide === 'BLUE' ? blue : red
          const loser = winner === red ? blue : red
          winner.wins += 1
          loser.losses += 1
          winner.points += tournament.scoring.win
          loser.points += tournament.scoring.loss
        }
      }

      const sorted = [...totals.values()]
        .sort((left, right) =>
          right.points - left.points ||
          right.wins - left.wins ||
          (right.scoreFor - right.scoreAgainst) - (left.scoreFor - left.scoreAgainst) ||
          right.scoreFor - left.scoreFor ||
          left.displayName.localeCompare(right.displayName),
        )
      let rank = 0
      let previousTiebreakers = ''
      return sorted.map((standing, index) => {
        const tiebreakers = [
          standing.points,
          standing.wins,
          standing.scoreFor - standing.scoreAgainst,
          standing.scoreFor,
        ].join(':')
        if (tiebreakers !== previousTiebreakers) rank = index + 1
        previousTiebreakers = tiebreakers
        return { ...standing, rank }
      })
    },
    async createTournament(request) {
      const tournament: Tournament = {
        id: createUuidV7(),
        organizationId: request.organizationId,
        venueIds: [...request.venueIds],
        gameTypeId: request.gameTypeId,
        name: request.name,
        ...(request.description ? { description: request.description } : {}),
        status: 'DRAFT',
        format: request.format,
        scoring: { win: 3, draw: 1, loss: 0, tiebreakers: ['WINS', 'SCORE_DIFFERENCE', 'SCORE_FOR'] },
        participantKind: 'PLAYER',
        squadSize: 1,
        minParticipants: request.minParticipants,
        ...(request.maxParticipants ? { maxParticipants: request.maxParticipants } : {}),
        registeredCount: 0,
        ...(request.startsAt ? { startsAt: request.startsAt } : {}),
        ...(request.registrationClosesAt ? { registrationClosesAt: request.registrationClosesAt } : {}),
        createdAt: new Date().toISOString(),
      }
      tournaments.set(tournament.id, tournament)
      registrations.set(tournament.id, [])
      matches.set(tournament.id, [])
      return tournament
    },
    async updateTournament(tournamentId, changes) {
      const tournament = tournaments.get(tournamentId)
      if (!tournament) throw new Error('Mock tournament was not found')
      const { venueIds, description, maxParticipants, startsAt, registrationClosesAt, ...fields } = changes
      const updated: Tournament = {
        ...tournament,
        ...fields,
        ...(venueIds === undefined ? {} : { venueIds: [...venueIds] }),
        ...(description === undefined
          ? {}
          : description === null ? { description: undefined } : { description }),
        ...(maxParticipants === undefined
          ? {}
          : maxParticipants === null ? { maxParticipants: undefined } : { maxParticipants }),
        ...(startsAt === undefined
          ? {}
          : startsAt === null ? { startsAt: undefined } : { startsAt }),
        ...(registrationClosesAt === undefined
          ? {}
          : registrationClosesAt === null
            ? { registrationClosesAt: undefined }
            : { registrationClosesAt }),
      }
      tournaments.set(tournamentId, updated)
      return updated
    },
    async deleteTournament(tournamentId) {
      tournaments.delete(tournamentId)
      registrations.delete(tournamentId)
      matches.delete(tournamentId)
    },
    async publishTournament(tournamentId) {
      return updateStatus(tournamentId, 'REGISTRATION_OPEN')
    },
    async startTournament(tournamentId) {
      const tournament = tournaments.get(tournamentId)
      if (!tournament) throw new Error('Mock tournament was not found')
      const participants = registrations.get(tournamentId) ?? []

      if (participants.length < tournament.minParticipants) {
        throw new Error('Not enough registered participants to start the tournament')
      }
      if (tournament.format.type === 'ROUND_ROBIN' && participants.length > 32) {
        throw new Error('Round Robin tournaments support at most 32 participants')
      }

      const updated = updateStatus(tournamentId, 'IN_PROGRESS')
      if (tournament.format.type !== 'ROUND_ROBIN') return updated

      const started = { ...updated, currentRound: 1 }
      tournaments.set(tournamentId, started)
      matches.set(
        tournamentId,
        createRoundRobinSchedule(tournamentId, participants, tournament.format.legs),
      )
      return started
    },
    async cancelTournament(tournamentId) {
      return updateStatus(tournamentId, 'CANCELLED')
    },
    async registerParticipant(tournamentId, request) {
      const tournament = tournaments.get(tournamentId)
      if (!tournament) throw new Error('Mock tournament was not found')
      const members = request.members ?? []
      const currentRegistrations = registrations.get(tournamentId) ?? []
      if (tournament.maxParticipants && currentRegistrations.length >= tournament.maxParticipants) {
        throw new Error('The tournament has reached its participant limit')
      }
      if (tournament.format.type === 'ROUND_ROBIN' && currentRegistrations.length >= 32) {
        throw new Error('Round Robin tournaments support at most 32 participants')
      }
      const registration: TournamentRegistration = {
        id: createUuidV7(),
        tournamentId,
        participantId: members[0]?.playerId ?? createUuidV7(),
        displayName: request.displayName,
        members,
        registeredAt: new Date().toISOString(),
      }
      registrations.set(tournamentId, [...currentRegistrations, registration])
      tournaments.set(tournamentId, {
        ...tournament,
        registeredCount: tournament.registeredCount + 1,
      })
      return registration
    },
    async updateRegistrationSeed(tournamentId, registrationId, seed) {
      const current = registrations.get(tournamentId) ?? []
      const existing = current.find((registration) => registration.id === registrationId)
      if (!existing) throw new Error('Mock registration was not found')
      const updated = { ...existing, ...(seed === null ? { seed: undefined } : { seed }) }
      registrations.set(tournamentId, current.map((registration) =>
        registration.id === registrationId ? updated : registration,
      ))
      return updated
    },
    async withdrawRegistration(tournamentId, registrationId) {
      const current = registrations.get(tournamentId) ?? []
      const updated = current.filter((registration) => registration.id !== registrationId)
      registrations.set(tournamentId, updated)
      const tournament = tournaments.get(tournamentId)
      if (tournament && updated.length !== current.length) {
        tournaments.set(tournamentId, {
          ...tournament,
          registeredCount: Math.max(0, tournament.registeredCount - 1),
        })
      }
    },
    async setMatchResult(tournamentId, matchId, result: TournamentManualResult) {
      const current = matches.get(tournamentId) ?? []
      const match = current.find((item) => item.id === matchId)
      if (!match) throw new Error('Mock tournament match was not found')
      const tournament = tournaments.get(tournamentId)
      if (
        tournament?.format.type !== 'ROUND_ROBIN' &&
        result.winnerSide === undefined &&
        result.redScore === result.blueScore
      ) {
        throw new Error('Single elimination matches cannot end in a draw')
      }
      const updated = {
        ...match,
        status: 'COMPLETED' as const,
        result: {
          source: 'MANUAL' as const,
          ...result,
          ...(match.table ? { venueId: match.table.venueId, tableId: match.table.tableId } : {}),
          completedAt: new Date().toISOString(),
        },
      }
      const updatedMatches = current.map((item) => item.id === matchId ? updated : item)
      matches.set(tournamentId, updatedMatches)
      if (
        tournament?.format.type === 'ROUND_ROBIN' &&
        updatedMatches.every((item) => item.status === 'COMPLETED')
      ) {
        tournaments.set(tournamentId, {
          ...tournament,
          status: 'COMPLETED',
          completedAt: new Date().toISOString(),
        })
      }
      return updated
    },
    async putMatchOnTable(tournamentId, matchId, table) {
      const tournament = inProgress(tournamentId)
      if (tournament.venueIds.length > 0 && !tournament.venueIds.includes(table.venueId)) {
        throw new Error('The venue is not one of the venues of the tournament')
      }
      return replaceMatch(tournamentId, matchId, (match) => {
        if (match.status !== 'READY') throw new Error('Only a match ready to be played can be put on a table')
        return { ...match, table: { venueId: table.venueId, tableId: table.tableId } }
      })
    },
    async freeMatchTable(tournamentId, matchId) {
      inProgress(tournamentId)
      return replaceMatch(tournamentId, matchId, (match) => {
        if (match.result) throw new Error('A match with a result keeps the table where it was played')
        const { table: _table, ...rest } = match
        return rest
      })
    },
    async listRejectedResults() {
      return []
    },
  }

  function replaceMatch(
    tournamentId: string,
    matchId: string,
    change: (match: TournamentMatch) => TournamentMatch,
  ) {
    const current = matches.get(tournamentId) ?? []
    const match = current.find((item) => item.id === matchId)
    if (!match) throw new Error('Mock tournament match was not found')
    const updated = change(match)
    matches.set(tournamentId, current.map((item) => item.id === matchId ? updated : item))
    return updated
  }

  function inProgress(tournamentId: string) {
    const tournament = tournaments.get(tournamentId)
    if (!tournament) throw new Error('Mock tournament was not found')
    if (tournament.status !== 'IN_PROGRESS') throw new Error('The tournament is not in progress')
    return tournament
  }

  function updateStatus(tournamentId: string, status: Tournament['status']) {
    const tournament = tournaments.get(tournamentId)
    if (!tournament) throw new Error('Mock tournament was not found')
    const updated = { ...tournament, status }
    tournaments.set(tournamentId, updated)
    return updated
  }

  function createRoundRobinSchedule(
    tournamentId: string,
    entries: readonly TournamentRegistration[],
    legs: number,
  ): TournamentMatch[] {
    const rotation: Array<TournamentRegistration | undefined> = [...entries]
    if (rotation.length % 2 !== 0) rotation.push(undefined)

    const matches: TournamentMatch[] = []
    const roundsPerLeg = rotation.length - 1
    for (let leg = 0; leg < legs; leg += 1) {
      for (let round = 0; round < roundsPerLeg; round += 1) {
        for (let slot = 0; slot < rotation.length / 2; slot += 1) {
          const first = rotation[slot]
          const second = rotation[rotation.length - slot - 1]
          if (!first || !second) continue

          const [red, blue] = (round + slot + leg) % 2 === 0
            ? [first, second]
            : [second, first]
          matches.push({
            id: createUuidV7(),
            tournamentId,
            round: leg * roundsPerLeg + round + 1,
            slot,
            status: 'READY',
            sides: [
              { side: 'RED', participantId: red.participantId, displayName: red.displayName },
              { side: 'BLUE', participantId: blue.participantId, displayName: blue.displayName },
            ],
          })
        }

        const tail = rotation.slice(1)
        const last = tail.pop()
        rotation.splice(0, rotation.length, rotation[0], last, ...tail)
      }
    }
    return matches
  }
}

export function createMockCommunicationServices(): CommunicationServices {
  const matches = createMockMatchServices()
  return {
    catalog: createMockCatalog(),
    matches,
    matchDisplay: {
      subscribe(match, onMatch, onStatus) {
        return matches.subscribe(match.tableId, onMatch, onStatus)
      },
    },
    matchEvents: createMockMatchEvents(matches),
    stats: createMockStats(matches),
    tournaments: createMockTournaments(),
    monitoring: createMockMonitoring(matches),
    devices: createMockDevices(),
  }
}
