import { describe, expect, it, vi } from 'vitest'
import type { MqttConnectionStatus } from '@domain/simulator'
import type { MqttClientService } from './MqttClientService'
import type { MqttMessage } from './MqttMessage'
import { createMqttTableStatusClient } from './MqttTableStatusClient'

const venueId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const tableId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f11'
const status = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f12',
  tableId,
  venueId,
  gameTypeId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13',
  status: 'IN_PROGRESS',
  mode: 'INDIVIDUAL',
  pointsToWin: 5,
  sides: [
    { side: 'RED', displayName: 'Rosso', score: 2 },
    { side: 'BLUE', displayName: 'Blu', score: 1 },
  ],
  startedAt: '2026-12-12T18:00:00.000Z',
}

function createService() {
  const stateHandlers = new Set<(status: MqttConnectionStatus) => void>()
  let messageHandler: ((message: MqttMessage) => void) | undefined
  const unsubscribe = vi.fn(async () => undefined)
  const service: MqttClientService = {
    connect: vi.fn(async () => {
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
      return { unsubscribe }
    }),
    isConnected: vi.fn(() => false),
  }
  return {
    service,
    unsubscribe,
    send(payload: unknown) {
      if (!messageHandler) throw new Error('Expected the status topic to be subscribed')
      messageHandler({
        id: 'mqtt-message-id',
        topic: 'unused',
        payload: JSON.stringify(payload),
        qos: 1,
        retain: true,
        timestamp: new Date(),
        direction: 'inbound',
      })
    },
  }
}

const connection = { url: 'ws://hub.local:9001', clientId: 'kiosk', username: 'kiosk' }

describe('createMqttTableStatusClient', () => {
  it('subscribes to the status of the table and shows the retained match', async () => {
    const { service, send } = createService()
    const onMatch = vi.fn()
    const onStatus = vi.fn()

    createMqttTableStatusClient(service, connection, venueId).subscribe(tableId, onMatch, onStatus)
    await vi.waitFor(() => expect(service.subscribe).toHaveBeenCalled())
    send(status)

    expect(service.connect).toHaveBeenCalledWith(connection)
    expect(service.subscribe).toHaveBeenCalledWith(
      `venues/${venueId}/tables/${tableId}/status`,
      expect.any(Function),
    )
    expect(onStatus).toHaveBeenCalledWith('connected')
    expect(onMatch).toHaveBeenCalledWith(expect.objectContaining({
      id: status.id,
      status: 'IN_PROGRESS',
      sides: status.sides,
    }))
  })

  it('ignores malformed payloads and statuses of another table', async () => {
    const { service, send } = createService()
    const onMatch = vi.fn()
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    createMqttTableStatusClient(service, connection, venueId).subscribe(tableId, onMatch, vi.fn())
    await vi.waitFor(() => expect(service.subscribe).toHaveBeenCalled())
    send({ ...status, pointsToWin: 0 })
    send({ ...status, tableId: status.gameTypeId })

    expect(onMatch).not.toHaveBeenCalled()
  })

  it('reports a failed connection and unsubscribes when disposed', async () => {
    const { service, unsubscribe } = createService()
    const onStatus = vi.fn()
    vi.spyOn(console, 'error').mockImplementation(() => undefined)

    const dispose = createMqttTableStatusClient(service, connection, venueId)
      .subscribe(tableId, vi.fn(), onStatus)
    await vi.waitFor(() => expect(service.subscribe).toHaveBeenCalled())
    await Promise.resolve()
    dispose()
    expect(unsubscribe).toHaveBeenCalled()

    vi.mocked(service.connect).mockRejectedValueOnce(new Error('refused'))
    createMqttTableStatusClient(service, connection, venueId).subscribe(tableId, vi.fn(), onStatus)
    await vi.waitFor(() => expect(onStatus).toHaveBeenCalledWith('error'))
  })
})
