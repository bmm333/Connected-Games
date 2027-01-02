import { describe, expect, it, vi } from 'vitest'
import type { SimulatorTable, TableCommandPublisher } from '@domain/simulator'
import type { MqttClientService } from '@infrastructure/realtime/MqttClientService'
import { createMqttTableCommandPublisher } from '@infrastructure/realtime/MqttTableCommandPublisher'
import { createTableCommandUseCase } from './TableCommandUseCase'

const table = {
  table: { id: 'table-1', name: 'Tavolo 1' },
  venue: { id: 'venue-1' },
  gameType: { id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13', name: 'Calcio balilla', mode: 'TEAM', pointsToWin: 7 },
} as unknown as SimulatorTable

describe('createTableCommandUseCase', () => {
  it('sends start, goal and cancel commands to the table, each with its own commandId', async () => {
    const publisher: TableCommandPublisher = { connect: vi.fn(), send: vi.fn(async () => undefined) }
    const commands = createTableCommandUseCase(publisher)

    const start = await commands.startMatch(table)
    const goal = await commands.scoreGoal(table, 'BLUE')
    const cancel = await commands.cancelMatch(table)

    expect(start).toMatchObject({
      type: 'StartMatch',
      source: 'EMULATED',
      payload: {
        gameTypeId: table.gameType.id,
        mode: 'TEAM',
        pointsToWin: 7,
        sides: [{ side: 'RED' }, { side: 'BLUE' }],
      },
    })
    expect(goal).toMatchObject({ type: 'ScoreGoal', payload: { side: 'BLUE' } })
    expect(cancel).toMatchObject({ type: 'EndMatch', payload: { reason: 'CANCELLED' } })
    expect(new Set([start.commandId, goal.commandId, cancel.commandId]).size).toBe(3)
    expect(start.commandId).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/)
    expect(publisher.send).toHaveBeenCalledWith('venue-1', 'table-1', start)
  })

  it('starts a tournament match with its id and the players of each side', async () => {
    const publisher: TableCommandPublisher = { connect: vi.fn(), send: vi.fn(async () => undefined) }
    const commands = createTableCommandUseCase(publisher)

    const start = await commands.startMatch(table, {
      id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f14',
      sides: [
        { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu' },
        { side: 'RED', participantId: 'player-red', displayName: 'Rosso' },
      ],
    })

    expect(start.payload).toEqual({
      gameTypeId: table.gameType.id,
      tournamentMatchId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f14',
      mode: 'TEAM',
      pointsToWin: 7,
      sides: [
        { side: 'RED', participantId: 'player-red', displayName: 'Rosso' },
        { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu' },
      ],
    })
    expect(publisher.send).toHaveBeenCalledWith('venue-1', 'table-1', start)
  })

  it('starts a friendly match without tournament match and without players', async () => {
    const commands = createTableCommandUseCase({ connect: vi.fn(), send: vi.fn(async () => undefined) })

    const start = await commands.startMatch(table)

    expect(start.payload).toEqual({
      gameTypeId: table.gameType.id,
      mode: 'TEAM',
      pointsToWin: 7,
      sides: [{ side: 'RED' }, { side: 'BLUE' }],
    })
  })

  it('publishes on the commands topic with QoS 1 and never retained', async () => {
    const service = { publish: vi.fn(async () => undefined), connect: vi.fn() } as unknown as MqttClientService
    const commands = createTableCommandUseCase(
      createMqttTableCommandPublisher(service, { url: 'ws://hub.local:9001', clientId: 'console' }),
    )

    const goal = await commands.scoreGoal(table, 'RED')

    expect(service.publish).toHaveBeenCalledWith(
      'venues/venue-1/tables/table-1/commands',
      JSON.stringify(goal),
      { qos: 1, retain: false },
    )
  })
})
