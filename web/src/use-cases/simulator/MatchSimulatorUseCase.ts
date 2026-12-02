import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type {
  MatchEndReason,
  MatchEventEnvelope,
  MatchEventPublisher,
  MatchSide,
  MqttConnectionStatus,
  SimulatorMatchOptions,
  SimulatedMatchParticipants,
  SimulatorTable,
} from '@domain/simulator'
import { createUuidV7 } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'

interface MatchState {
  readonly table: SimulatorTable
  readonly matchId: string
  seq: number
  redScore: number
  blueScore: number
}

export interface MatchSimulatorUseCase {
  connect(): Promise<void>
  listVenues(): ReturnType<SimulatorCatalogRepository['listVenues']>
  listTables(venueId: string): Promise<readonly SimulatorTable[]>
  startMatch(
    table: SimulatorTable,
    participants?: SimulatedMatchParticipants,
    options?: SimulatorMatchOptions,
  ): Promise<MatchEventEnvelope>
  scoreGoal(tableId: string, side: MatchSide): Promise<readonly MatchEventEnvelope[]>
  endMatch(tableId: string, reason?: MatchEndReason): Promise<MatchEventEnvelope>
  subscribeAcks(venueId: string, onAck: (payload: unknown) => void): Promise<() => Promise<void>>
  subscribeConnectionState(onState: (status: MqttConnectionStatus) => void): () => void
}

export function createMatchSimulatorUseCase(
  catalog: SimulatorCatalogRepository,
  publisher: MatchEventPublisher,
): MatchSimulatorUseCase {
  const matches = new Map<string, MatchState>()

  function createEvent(state: MatchState, type: MatchEventEnvelope['type'], payload: Readonly<Record<string, unknown>>) {
    state.seq += 1
    return {
      eventId: createUuidV7(),
      // The tenant is the organization that owns the venue (contracts/asyncapi)
      tenantId: state.table.venue.organizationId,
      venueId: state.table.venue.id,
      tableId: state.table.table.id,
      matchId: state.matchId,
      seq: state.seq,
      type,
      occurredAt: new Date().toISOString(),
      source: 'EMULATED' as const,
      payload,
    }
  }

  async function publish(state: MatchState, event: MatchEventEnvelope) {
    await publisher.publish(
      communicationRoutes.mqttMatchEvents(state.table.venue.id, state.table.table.id, state.matchId),
      event,
    )
    return event
  }

  return {
    connect: () => publisher.connect(),
    listVenues: () => catalog.listVenues(),
    async listTables(venueId) {
      const [venue, tables, gameTypes] = await Promise.all([
        catalog.getVenue(venueId),
        catalog.listTables(venueId),
        catalog.listGameTypes(),
      ])
      const gameTypesById = new Map(gameTypes.map((gameType) => [gameType.id, gameType]))
      return tables.flatMap((table) => {
        const gameType = gameTypesById.get(table.gameTypeId)
        return gameType ? [{ table, venue, gameType }] : []
      })
    },
    async startMatch(table, participants = {}, options = {}) {
      const state: MatchState = {
        table,
        matchId: createUuidV7(),
        seq: 0,
        redScore: 0,
        blueScore: 0,
      }
      matches.set(table.table.id, state)
      return publish(state, createEvent(state, 'MatchStarted', {
        gameTypeId: table.gameType.id,
        ...(options.tournamentMatchId?.trim()
          ? { tournamentMatchId: options.tournamentMatchId.trim() }
          : {}),
        mode: table.gameType.mode,
        pointsToWin: table.gameType.pointsToWin,
        sides: [
          {
            side: 'RED',
            displayName: participants.RED?.displayName ?? 'Red',
            ...(participants.RED?.participantId?.trim()
              ? { participantId: participants.RED.participantId.trim() }
              : {}),
          },
          {
            side: 'BLUE',
            displayName: participants.BLUE?.displayName ?? 'Blue',
            ...(participants.BLUE?.participantId?.trim()
              ? { participantId: participants.BLUE.participantId.trim() }
              : {}),
          },
        ],
      }))
    },
    async scoreGoal(tableId, side) {
      const state = matches.get(tableId)
      if (!state) throw new Error('No active match for this table')
      if (side === 'RED') state.redScore += 1
      else state.blueScore += 1
      const events = [await publish(state, createEvent(state, 'GoalScored', { side }))]
      if (state.redScore >= state.table.gameType.pointsToWin ||
        state.blueScore >= state.table.gameType.pointsToWin) {
        events.push(await finishMatch(state, 'SCORE_REACHED'))
      }
      return events
    },
    async endMatch(tableId, reason = 'CANCELLED') {
      const state = matches.get(tableId)
      if (!state) throw new Error('No active match for this table')
      return finishMatch(state, reason)
    },
    subscribeAcks: (venueId, onAck) => publisher.subscribeAck(venueId, onAck),
    subscribeConnectionState: (onState) => publisher.subscribeConnectionState(onState),
  }

  async function finishMatch(state: MatchState, reason: MatchEndReason) {
    const winnerSide = state.redScore === state.blueScore
      ? undefined
      : state.redScore > state.blueScore ? 'RED' : 'BLUE'
    const event = createEvent(state, 'MatchEnded', {
      reason,
      finalScore: [
        { side: 'RED', score: state.redScore },
        { side: 'BLUE', score: state.blueScore },
      ],
      ...(reason !== 'CANCELLED' && winnerSide ? { winnerSide } : {}),
    })
    matches.delete(state.table.table.id)
    return publish(state, event)
  }
}
