import { describe, expect, it, vi } from 'vitest'
import type { CommunicationServices, MatchEventEnvelope } from '@domain/simulator'
import { createCommunicationServices } from '@infrastructure/communication/createCommunicationServices'
import { communicationRoutes } from '@shared/communication/config'
import { createMockCommunicationServices } from './MockCommunicationServices'

const UUID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const COMPLETED_EVENT_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f23'
const THIRD_PLAYER_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f24'
const VENUE_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f30'
const SECOND_VENUE_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f31'
const OTHER_VENUE_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f32'
const TABLE_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f33'

describe('communication service implementations', () => {
  it('exposes the same service interfaces in mock and real mode', () => {
    const mock: CommunicationServices = createCommunicationServices({
      useMocks: true,
      apiBaseUrl: '',
    })
    const real: CommunicationServices = createCommunicationServices({
      useMocks: false,
      apiBaseUrl: 'https://api.example.test',
      sseUrl: 'https://stream.example.test',
      mqttUrl: 'wss://broker.example.test/mqtt',
    }, vi.fn<typeof fetch>())

    for (const services of [mock, real]) {
      expect(services.catalog.resolveTableByCode).toBeTypeOf('function')
      expect(services.matches.getCurrentMatch).toBeTypeOf('function')
      expect(services.matches.subscribe).toBeTypeOf('function')
      expect(services.matchEvents.publish).toBeTypeOf('function')
      expect(services.matchEvents.subscribeMatchCompleted).toBeTypeOf('function')
      expect(services.monitoring.getVenueHub).toBeTypeOf('function')
      expect(services.monitoring.listTablesActivity).toBeTypeOf('function')
      expect(services.monitoring.listHubs).toBeTypeOf('function')
      expect(services.devices.listVenueDevices).toBeTypeOf('function')
      expect(services.devices.unpairDevice).toBeTypeOf('function')
    }
  })

  it('requires an authenticated fetch implementation in real mode', () => {
    expect(() => createCommunicationServices({
      useMocks: false,
      apiBaseUrl: '',
    })).toThrow('authenticated fetch')
  })

  it('creates a Round Robin schedule and counts draws in mock standings', async () => {
    const services = createMockCommunicationServices()
    const tournament = await services.tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID],
      gameTypeId: UUID,
      name: 'Mock Round Robin',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 2 },
    })
    await services.tournaments.publishTournament(tournament.id)
    for (const [index, playerId] of [UUID, COMPLETED_EVENT_ID, THIRD_PLAYER_ID].entries()) {
      await services.tournaments.registerParticipant(tournament.id, {
        displayName: `Player ${index + 1}`,
        members: [{ playerId, displayName: `Player ${index + 1}` }],
      })
    }

    await services.tournaments.startTournament(tournament.id)
    const matches = await services.tournaments.listMatches(tournament.id)
    const distinctPairings = new Set(matches.map((match) =>
      match.sides.map((side) => side.participantId).sort().join(':'),
    ))

    expect(matches).toHaveLength(6)
    expect(distinctPairings).toHaveLength(3)

    await services.tournaments.setMatchResult(tournament.id, matches[0].id, {
      redScore: 2,
      blueScore: 2,
    })
    const standings = await services.tournaments.getStandings(tournament.id)
    expect(standings).toHaveLength(3)
    expect(standings.reduce((total, standing) => total + standing.draws, 0)).toBe(2)
    expect(standings.reduce((total, standing) => total + standing.played, 0)).toBe(2)
  })

  it('lists the tournaments whose venues hold the venue filter', async () => {
    const { tournaments } = createMockCommunicationServices()
    const shared = await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID, SECOND_VENUE_ID],
      gameTypeId: UUID,
      name: 'Coppa dei due bar',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    const single = await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID],
      gameTypeId: UUID,
      name: 'Coppa del bar',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [],
      gameTypeId: UUID,
      name: 'Coppa senza locali',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })

    expect(shared.venueIds).toEqual([VENUE_ID, SECOND_VENUE_ID])
    expect((await tournaments.listTournaments({ venueId: VENUE_ID })).map((item) => item.id))
      .toEqual([shared.id, single.id])
    expect((await tournaments.listTournaments({ venueId: SECOND_VENUE_ID })).map((item) => item.id))
      .toEqual([shared.id])
    expect(await tournaments.listTournaments({ venueId: OTHER_VENUE_ID })).toEqual([])

    const moved = await tournaments.updateTournament(single.id, {
      venueIds: [SECOND_VENUE_ID, OTHER_VENUE_ID],
    })
    expect(moved.venueIds).toEqual([SECOND_VENUE_ID, OTHER_VENUE_ID])
    expect((await tournaments.listTournaments({ venueId: OTHER_VENUE_ID })).map((item) => item.id))
      .toEqual([single.id])
    expect((await tournaments.updateTournament(single.id, { name: 'Coppa rinominata' })).venueIds)
      .toEqual([SECOND_VENUE_ID, OTHER_VENUE_ID])
  })

  it('puts a ready match on a table, lists it by venue and frees it', async () => {
    const { tournaments } = createMockCommunicationServices()
    const tournament = await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID, SECOND_VENUE_ID],
      gameTypeId: UUID,
      name: 'Coppa dei due bar',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    await tournaments.publishTournament(tournament.id)
    for (const [index, playerId] of [UUID, COMPLETED_EVENT_ID].entries()) {
      await tournaments.registerParticipant(tournament.id, {
        displayName: `Player ${index + 1}`,
        members: [{ playerId, displayName: `Player ${index + 1}` }],
      })
    }
    await tournaments.startTournament(tournament.id)
    const [match] = await tournaments.listMatches(tournament.id, { status: 'READY' })

    expect(await tournaments.listMatches(tournament.id, { venueId: VENUE_ID })).toEqual([])

    const onTable = await tournaments.putMatchOnTable(tournament.id, match.id, {
      venueId: VENUE_ID,
      tableId: TABLE_ID,
    })
    expect(onTable.table).toEqual({ venueId: VENUE_ID, tableId: TABLE_ID })
    expect(await tournaments.listMatches(tournament.id, { status: 'READY', venueId: VENUE_ID }))
      .toEqual([onTable])
    expect(await tournaments.listMatches(tournament.id, { venueId: SECOND_VENUE_ID })).toEqual([])
    expect((await tournaments.getMatch(tournament.id, match.id))?.table)
      .toEqual({ venueId: VENUE_ID, tableId: TABLE_ID })

    const moved = await tournaments.putMatchOnTable(tournament.id, match.id, {
      venueId: SECOND_VENUE_ID,
      tableId: TABLE_ID,
    })
    expect(moved.table?.venueId).toBe(SECOND_VENUE_ID)
    expect(await tournaments.listMatches(tournament.id, { venueId: VENUE_ID })).toEqual([])

    const freed = await tournaments.freeMatchTable(tournament.id, match.id)
    expect(freed.table).toBeUndefined()
    expect(await tournaments.listMatches(tournament.id, { venueId: SECOND_VENUE_ID })).toEqual([])
    expect(await tournaments.listRejectedResults(tournament.id)).toEqual([])
  })

  it('keeps the table of a played match in the match and in its result', async () => {
    const { tournaments } = createMockCommunicationServices()
    const tournament = await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID],
      gameTypeId: UUID,
      name: 'Coppa del bar',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    await tournaments.publishTournament(tournament.id)
    for (const [index, playerId] of [UUID, COMPLETED_EVENT_ID, THIRD_PLAYER_ID].entries()) {
      await tournaments.registerParticipant(tournament.id, {
        displayName: `Player ${index + 1}`,
        members: [{ playerId, displayName: `Player ${index + 1}` }],
      })
    }
    await tournaments.startTournament(tournament.id)
    const [match] = await tournaments.listMatches(tournament.id)
    await tournaments.putMatchOnTable(tournament.id, match.id, {
      venueId: VENUE_ID,
      tableId: TABLE_ID,
    })
    const played = await tournaments.setMatchResult(tournament.id, match.id, { redScore: 5, blueScore: 3 })

    expect(played.result).toMatchObject({ source: 'MANUAL', venueId: VENUE_ID, tableId: TABLE_ID })
    expect((await tournaments.getTournament(tournament.id))?.status).toBe('IN_PROGRESS')
    await expect(tournaments.freeMatchTable(tournament.id, match.id))
      .rejects.toThrow('A match with a result keeps the table where it was played')
    await expect(tournaments.putMatchOnTable(tournament.id, match.id, {
      venueId: VENUE_ID,
      tableId: TABLE_ID,
    })).rejects.toThrow('Only a match ready to be played can be put on a table')
    expect((await tournaments.listMatches(tournament.id, { venueId: VENUE_ID }))[0].table)
      .toEqual({ venueId: VENUE_ID, tableId: TABLE_ID })
  })

  it('records a manual result without a place when the match has no table', async () => {
    const { tournaments } = createMockCommunicationServices()
    const tournament = await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID],
      gameTypeId: UUID,
      name: 'Coppa del bar',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    await tournaments.publishTournament(tournament.id)
    for (const [index, playerId] of [UUID, COMPLETED_EVENT_ID].entries()) {
      await tournaments.registerParticipant(tournament.id, {
        displayName: `Player ${index + 1}`,
        members: [{ playerId, displayName: `Player ${index + 1}` }],
      })
    }
    await tournaments.startTournament(tournament.id)
    const [match] = await tournaments.listMatches(tournament.id)

    const played = await tournaments.setMatchResult(tournament.id, match.id, { redScore: 5, blueScore: 3 })

    expect(played.result?.venueId).toBeUndefined()
    expect(played.result?.tableId).toBeUndefined()
  })

  it('refuses a table outside the venues of the tournament or when it is not in progress', async () => {
    const { tournaments } = createMockCommunicationServices()
    const tournament = await tournaments.createTournament({
      organizationId: UUID,
      venueIds: [VENUE_ID],
      gameTypeId: UUID,
      name: 'Coppa del bar',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    await tournaments.publishTournament(tournament.id)
    for (const [index, playerId] of [UUID, COMPLETED_EVENT_ID].entries()) {
      await tournaments.registerParticipant(tournament.id, {
        displayName: `Player ${index + 1}`,
        members: [{ playerId, displayName: `Player ${index + 1}` }],
      })
    }
    await expect(tournaments.freeMatchTable(tournament.id, UUID))
      .rejects.toThrow('The tournament is not in progress')
    await tournaments.startTournament(tournament.id)
    const [match] = await tournaments.listMatches(tournament.id)

    await expect(tournaments.putMatchOnTable(tournament.id, match.id, {
      venueId: SECOND_VENUE_ID,
      tableId: TABLE_ID,
    })).rejects.toThrow('The venue is not one of the venues of the tournament')
    await tournaments.putMatchOnTable(tournament.id, match.id, { venueId: VENUE_ID, tableId: TABLE_ID })
    await tournaments.cancelTournament(tournament.id)

    await expect(tournaments.putMatchOnTable(tournament.id, match.id, {
      venueId: VENUE_ID,
      tableId: TABLE_ID,
    })).rejects.toThrow('The tournament is not in progress')
    await expect(tournaments.freeMatchTable(tournament.id, match.id))
      .rejects.toThrow('The tournament is not in progress')
    expect((await tournaments.getMatch(tournament.id, match.id))?.table)
      .toEqual({ venueId: VENUE_ID, tableId: TABLE_ID })
  })

  it('shares mock MQTT match events with the mock Match stream and completion subscribers', async () => {
    const services = createMockCommunicationServices()
    const venues = await services.catalog.listVenues()
    const tables = await services.catalog.listTables(venues[0].id)
    const table = tables[0]
    const loaded: string[] = []
    let completedMatchId: string | undefined
    let completedEventId: string | undefined
    const unsubscribeStream = services.matches.subscribe(table.id, (match) => {
      loaded.push(match.status)
    }, () => undefined)
    const unsubscribeCompleted = await services.matchEvents.subscribeMatchCompleted((match) => {
      completedMatchId = match.matchId
      completedEventId = match.eventId
    })

    await services.matchEvents.connect()
    const started = createEvent(table.venueId, table.id, UUID, 1, 'MatchStarted', {
      gameTypeId: table.gameTypeId,
      mode: 'INDIVIDUAL',
      pointsToWin: 1,
      sides: [{ side: 'RED' }, { side: 'BLUE' }],
    })
    await services.matchEvents.publish(
      communicationRoutes.mqttMatchEvents(started.venueId, started.tableId, started.matchId),
      started,
    )
    const goal = createEvent(table.venueId, table.id, UUID, 2, 'GoalScored', { side: 'RED' })
    await services.matchEvents.publish(
      communicationRoutes.mqttMatchEvents(goal.venueId, goal.tableId, goal.matchId),
      goal,
    )
    const ended = createEvent(table.venueId, table.id, UUID, 3, 'MatchEnded', {
      reason: 'SCORE_REACHED',
      finalScore: [{ side: 'RED', score: 1 }, { side: 'BLUE', score: 0 }],
      winnerSide: 'RED',
    })
    await services.matchEvents.publish(
      communicationRoutes.mqttMatchEvents(ended.venueId, ended.tableId, ended.matchId),
      ended,
    )

    expect(await services.matches.getCurrentMatch(table.id)).toMatchObject({
      id: UUID,
      tableId: table.id,
      status: 'COMPLETED',
      winnerSide: 'RED',
    })
    expect(completedMatchId).toBe(UUID)
    expect(completedEventId).toBe(COMPLETED_EVENT_ID)
    expect(loaded).toContain('IN_PROGRESS')
    expect(loaded).toContain('COMPLETED')
    expect(await services.stats.getVenueSummary(table.venueId)).toEqual({
      venueId: table.venueId,
      matches: 1,
      totalPoints: 1,
      averageDurationSeconds: 0,
      lastMatchAt: '2026-11-25T18:00:00.000Z',
      byGameType: [{
        gameTypeId: table.gameTypeId,
        matches: 1,
        totalPoints: 1,
        averageDurationSeconds: 0,
      }],
    })
    unsubscribeStream()
    await unsubscribeCompleted()
  })

  it('shows the hub of the demo venue online and no hub for another venue', async () => {
    const services = createMockCommunicationServices()
    const [venue] = await services.catalog.listVenues()
    const tables = await services.catalog.listTables(venue.id)

    const hub = await services.monitoring.getVenueHub(venue.id)

    expect(hub).toMatchObject({
      venueId: venue.id,
      online: true,
      pendingEvents: 0,
      localBroker: true,
      tables: tables.map((table) => table.id),
    })
    expect(Date.parse(hub?.lastStatusAt ?? '')).not.toBeNaN()
    expect(await services.monitoring.getVenueHub(OTHER_VENUE_ID)).toBeUndefined()
    expect(await services.monitoring.listHubs()).toEqual([
      expect.objectContaining({ venueId: venue.id, online: true }),
    ])
  })

  it('reports the demo match in progress and follows the events of the other tables', async () => {
    const services = createMockCommunicationServices()
    const [venue] = await services.catalog.listVenues()
    const [demoTable, idleTable] = await services.catalog.listTables(venue.id)
    const demoMatch = await services.matches.getCurrentMatch(demoTable.id)

    expect(await services.monitoring.listTablesActivity(venue.id)).toEqual([
      expect.objectContaining({ tableId: demoTable.id, currentMatchId: demoMatch?.id }),
    ])
    expect(await services.monitoring.listTablesActivity(OTHER_VENUE_ID)).toEqual([])

    const started = {
      ...createEvent(venue.id, idleTable.id, UUID, 1, 'MatchStarted', {
        gameTypeId: idleTable.gameTypeId,
        mode: 'INDIVIDUAL',
        pointsToWin: 1,
        sides: [{ side: 'RED' }, { side: 'BLUE' }],
      }),
      occurredAt: '2027-01-02T15:00:00.000Z',
    }
    await services.matchEvents.publish(
      communicationRoutes.mqttMatchEvents(started.venueId, started.tableId, started.matchId),
      started,
    )
    const ended = {
      ...createEvent(venue.id, idleTable.id, UUID, 2, 'MatchEnded', {
        reason: 'CANCELLED',
      }),
      occurredAt: '2027-01-02T15:01:00.000Z',
    }
    await services.matchEvents.publish(
      communicationRoutes.mqttMatchEvents(ended.venueId, ended.tableId, ended.matchId),
      ended,
    )

    expect(await services.monitoring.listTablesActivity(venue.id)).toEqual([
      { tableId: idleTable.id, lastEventAt: '2027-01-02T15:01:00.000Z' },
      expect.objectContaining({ tableId: demoTable.id, currentMatchId: demoMatch?.id }),
    ])
  })

  it('lists the paired screen of the demo table and unpairs it', async () => {
    const services = createMockCommunicationServices()
    const [venue] = await services.catalog.listVenues()
    const [demoTable] = await services.catalog.listTables(venue.id)

    const [screen, ...others] = await services.devices.listVenueDevices(venue.id)

    expect(others).toEqual([])
    expect(screen).toMatchObject({ venueId: venue.id, tableId: demoTable.id, surface: 'KIOSK' })
    expect(await services.devices.listVenueDevices(OTHER_VENUE_ID)).toEqual([])

    await services.devices.unpairDevice(screen.id)
    await services.devices.unpairDevice(screen.id)

    expect(await services.devices.listVenueDevices(venue.id)).toEqual([])
  })

  it('has no venue summary before a match is completed', async () => {
    const services = createMockCommunicationServices()
    const [venue] = await services.catalog.listVenues()

    expect(await services.stats.getVenueSummary(venue.id)).toBeUndefined()
  })
})

function createEvent(
  venueId: string,
  tableId: string,
  matchId: string,
  seq: number,
  type: MatchEventEnvelope['type'],
  payload: Readonly<Record<string, unknown>>,
): MatchEventEnvelope {
  return {
    eventId: seq === 3 ? COMPLETED_EVENT_ID : UUID.slice(0, -2) + String(20 + seq),
    tenantId: UUID,
    venueId,
    tableId,
    matchId,
    seq,
    type,
    occurredAt: '2026-11-25T18:00:00.000Z',
    source: 'EMULATED',
    payload,
  }
}
