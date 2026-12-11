import { describe, expect, it, vi } from 'vitest'
import type { Match, MatchMqttClient, MqttConnectionStatus } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'
import type { MqttClientService } from './MqttClientService'
import type { MqttMessage } from './MqttMessage'
import { createMqttMatchDisplayClient } from './MqttMatchDisplayClient'

const id = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const match: Match = {
  id,
  tableId: id,
  venueId: id,
  gameTypeId: id,
  status: 'IN_PROGRESS',
  mode: 'INDIVIDUAL',
  pointsToWin: 5,
  sides: [
    { side: 'RED', displayName: 'Rosso', score: 2 },
    { side: 'BLUE', displayName: 'Blu', score: 1 },
  ],
  startedAt: '2026-11-25T18:00:00.000Z',
}

function createService() {
  const stateHandlers = new Set<(status: MqttConnectionStatus) => void>()
  let messageHandler: ((message: MqttMessage) => void) | undefined
  const service: MqttClientService = {
    connect: vi.fn(async () => {
      stateHandlers.forEach((handler) => handler('connecting'))
      stateHandlers.forEach((handler) => handler('connected'))
    }),
    disconnect: vi.fn(async () => undefined),
    subscribeConnectionState: vi.fn((handler) => {
      stateHandlers.add(handler)
      return () => stateHandlers.delete(handler)
    }),
    publish: vi.fn(async () => undefined),
    subscribe: vi.fn(async (_topic, handler) => {
      messageHandler = handler
      return { unsubscribe: vi.fn(async () => undefined) }
    }),
    isConnected: vi.fn(() => false),
  }
  return {
    service,
    emitStatus: (status: MqttConnectionStatus) =>
      stateHandlers.forEach((handler) => handler(status)),
    send: (payload: unknown) => {
      if (!messageHandler) throw new Error('Expected the MQTT topic to be subscribed')
      messageHandler({
        id: 'mqtt-message-id',
        topic: communicationRoutes.mqttMatchEvents(id, id, id),
        payload: JSON.stringify(payload),
        qos: 1,
        retain: false,
        timestamp: new Date(),
        direction: 'inbound',
      })
    },
  }
}

function matchEvent(
  type: 'GoalScored' | 'MatchEnded',
  seq: number,
  payload: Readonly<Record<string, unknown>>,
  eventId = `018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f${String(seq).padStart(2, '0')}`,
) {
  return {
    eventId,
    tenantId: id,
    venueId: id,
    tableId: id,
    matchId: id,
    seq,
    type,
    occurredAt: '2026-11-25T18:01:00.000Z',
    source: 'EMULATED',
    payload,
  }
}

describe('MqttMatchDisplayClient', () => {
  it('subscribes to the contract topic and applies unique scores and final results', async () => {
    const { service, send } = createService()
    const updates: Match[] = []
    const display: MatchMqttClient = createMqttMatchDisplayClient(service, {
      url: 'wss://broker.example.test/mqtt',
      clientId: 'kiosk-test',
    })

    display.subscribe(match, (nextMatch) => updates.push(nextMatch), vi.fn())
    await vi.waitFor(() => expect(service.subscribe).toHaveBeenCalledOnce())
    expect(service.subscribe).toHaveBeenCalledWith(
      communicationRoutes.mqttMatchEvents(id, id, id),
      expect.any(Function),
    )

    const goal = matchEvent('GoalScored', 5, { side: 'RED' })
    send(goal)
    send(goal)
    expect(updates.at(-1)?.sides.find((side) => side.side === 'RED')?.score).toBe(3)
    expect(updates).toHaveLength(1)

    send(matchEvent('MatchEnded', 6, {
      reason: 'SCORE_REACHED',
      finalScore: [{ side: 'RED', score: 5 }, { side: 'BLUE', score: 3 }],
      winnerSide: 'RED',
    }))
    expect(updates.at(-1)).toMatchObject({
      status: 'COMPLETED',
      winnerSide: 'RED',
      sides: [{ side: 'RED', score: 5 }, { side: 'BLUE', score: 3 }],
    })
  })

  it('reports offline and reconnecting connection states', () => {
    const { service, emitStatus } = createService()
    const statuses: string[] = []
    const display = createMqttMatchDisplayClient(service, {
      url: 'wss://broker.example.test/mqtt',
      clientId: 'kiosk-test',
    })

    display.subscribe(match, vi.fn(), (status) => statuses.push(status))
    emitStatus('offline')
    emitStatus('reconnecting')
    emitStatus('connected')

    expect(statuses).toContain('disconnected')
    expect(statuses).toContain('retrying')
    expect(statuses.at(-1)).toBe('connected')
  })
})
