import { describe, expect, it, vi } from 'vitest'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type {
  MatchEventEnvelope,
  MatchEventPublisher,
  MatchStartedPayload,
  SimulatorTable,
} from '@domain/simulator'
import { createMatchSimulatorUseCase } from './MatchSimulatorUseCase'

const table: SimulatorTable = {
  table: {
    id: 'table-1',
    venueId: 'venue-1',
    name: 'Table 1',
    code: 'table-1',
    gameTypeId: 'game-1',
    status: 'FREE',
  },
  venue: {
    id: 'venue-1',
    name: 'Venue',
    city: 'Rome',
    type: 'PUBLIC',
    address: 'Via Roma 1',
    organizationId: 'org-1',
  },
  gameType: {
    id: 'game-1',
    name: 'Foosball',
    mode: 'INDIVIDUAL',
    participantsPerSide: 1,
    pointsToWin: 2,
  },
}

function createSimulator() {
  const published: MatchEventEnvelope[] = []
  const topics: string[] = []
  const catalog: SimulatorCatalogRepository = {
    resolveTableByCode: vi.fn(),
    listVenues: vi.fn().mockResolvedValue([table.venue]),
    getVenue: vi.fn().mockResolvedValue(table.venue),
    listTables: vi.fn().mockResolvedValue([
      table.table,
      { ...table.table, id: 'table-2', gameTypeId: 'unknown-game' },
    ]),
    listGameTypes: vi.fn().mockResolvedValue([table.gameType]),
  }
  const publisher: MatchEventPublisher = {
    connect: vi.fn(),
    publish: vi.fn(async (topic, event) => {
      topics.push(topic)
      published.push(event)
    }),
    subscribeAck: vi.fn(),
    subscribeMatchCompleted: vi.fn(),
    subscribeConnectionState: vi.fn(() => () => undefined),
  }
  return {
    simulator: createMatchSimulatorUseCase(catalog, publisher),
    published,
    topics,
  }
}

describe('MatchSimulatorUseCase', () => {
  it('lists the tables of a venue with their game type', async () => {
    const { simulator } = createSimulator()

    const tables = await simulator.listTables('venue-1')

    expect(tables).toEqual([table])
  })

  it('publishes on the match topic with seq from 1 and the venue organization as tenant', async () => {
    const { simulator, published, topics } = createSimulator()

    const started = await simulator.startMatch(table)
    await simulator.scoreGoal(table.table.id, 'BLUE')

    expect(topics).toEqual([
      `venues/venue-1/tables/table-1/matches/${started.matchId}/events`,
      `venues/venue-1/tables/table-1/matches/${started.matchId}/events`,
    ])
    expect(published.map((event) => event.seq)).toEqual([1, 2])
    expect(started).toMatchObject({
      tenantId: 'org-1',
      venueId: 'venue-1',
      tableId: 'table-1',
      source: 'EMULATED',
      payload: { gameTypeId: 'game-1', mode: 'INDIVIDUAL', pointsToWin: 2 },
    })
    expect(started.payload).not.toHaveProperty('tournamentMatchId')
  })

  it('publishes player IDs as participant IDs without substituting session IDs', async () => {
    const { simulator } = createSimulator()

    const started = await simulator.startMatch(table, {
      RED: { participantId: 'player-uuid-red' },
      BLUE: { participantId: 'guest-player-uuid-blue' },
    })

    expect(started.payload.sides).toEqual([
      { side: 'RED', displayName: 'Red', participantId: 'player-uuid-red' },
      { side: 'BLUE', displayName: 'Blue', participantId: 'guest-player-uuid-blue' },
    ])
  })

  it('publishes the selected tournament match ID in MatchStarted', async () => {
    const { simulator } = createSimulator()

    const started = await simulator.startMatch(table, {
      RED: { participantId: 'player-red', displayName: 'Rosso' },
      BLUE: { participantId: 'player-blue', displayName: 'Blu' },
    }, {
      tournamentMatchId: 'tournament-match-1',
    })

    expect(started.payload).toMatchObject({
      tournamentMatchId: 'tournament-match-1',
      sides: [
        { side: 'RED', participantId: 'player-red', displayName: 'Rosso' },
        { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu' },
      ],
    })
  })

  it('models tournamentMatchId as optional on MatchStarted', () => {
    const friendly: MatchStartedPayload = {
      gameTypeId: 'game-1',
      mode: 'INDIVIDUAL',
      pointsToWin: 2,
      sides: [{ side: 'RED' }, { side: 'BLUE' }],
    }
    const tournament: MatchStartedPayload = {
      ...friendly,
      tournamentMatchId: 'tournament-match-1',
    }

    expect(friendly.tournamentMatchId).toBeUndefined()
    expect(tournament.tournamentMatchId).toBe('tournament-match-1')
  })

  it('ends automatically at pointsToWin and rejects further goals', async () => {
    const { simulator, published } = createSimulator()

    const started = await simulator.startMatch(table)
    await simulator.scoreGoal(table.table.id, 'RED')
    const finalEvents = await simulator.scoreGoal(table.table.id, 'RED')

    expect(finalEvents.map((event) => event.type)).toEqual(['GoalScored', 'MatchEnded'])
    expect(finalEvents[1]).toMatchObject({
      type: 'MatchEnded',
      payload: {
        reason: 'SCORE_REACHED',
        winnerSide: 'RED',
      },
    })
    expect(started.eventId).toMatch(UUID_V7_PATTERN)
    expect(started.matchId).toMatch(UUID_V7_PATTERN)
    await expect(simulator.scoreGoal(table.table.id, 'BLUE'))
      .rejects.toThrow('No active match for this table')
    expect(published.map((event) => event.type)).toEqual([
      'MatchStarted',
      'GoalScored',
      'GoalScored',
      'MatchEnded',
    ])
  })

  it('does not include a winner for a cancelled match', async () => {
    const { simulator } = createSimulator()
    await simulator.startMatch(table)
    await simulator.scoreGoal(table.table.id, 'RED')

    const ended = await simulator.endMatch(table.table.id, 'CANCELLED')

    expect(ended.payload).toEqual({
      reason: 'CANCELLED',
      finalScore: [
        { side: 'RED', score: 1 },
        { side: 'BLUE', score: 0 },
      ],
    })
  })
})

const UUID_V7_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/
