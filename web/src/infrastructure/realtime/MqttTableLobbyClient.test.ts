import { afterEach, describe, expect, it, vi } from 'vitest'
import type { MqttConnectionStatus, TableLobbyState } from '@domain/simulator'
import type { MqttClientService } from './MqttClientService'
import type { MqttMessage } from './MqttMessage'
import { createMqttTableLobbyClient } from './MqttTableLobbyClient'

const LOBBY = 'venues/venue-1/tables/table-1/lobby'
const PRESENCE = 'venues/venue-1/hub/presence'
const lobby = { joinCode: 'abc', seats: [{ side: 'RED', participantId: 'p1', displayName: 'Ada' }] }

async function follow() {
  const states = new Set<(status: MqttConnectionStatus) => void>()
  const topics = new Map<string, (message: MqttMessage) => void>()
  const unsubscribe = vi.fn(async () => undefined)
  const service = {
    connect: vi.fn(async () => states.forEach((handler) => handler('connected'))),
    subscribeConnectionState: (handler: (status: MqttConnectionStatus) => void) => {
      states.add(handler)
      return () => states.delete(handler)
    },
    subscribe: vi.fn(async (topic: string, handler: (message: MqttMessage) => void) => {
      topics.set(topic, handler)
      return { unsubscribe }
    }),
    isConnected: () => false,
  } as unknown as MqttClientService
  const seen: TableLobbyState[] = []
  const stop = createMqttTableLobbyClient(service, { url: 'ws://hub.local:9001', clientId: 'kiosk' }, 'venue-1')
    .subscribe('table-1', (state) => seen.push(state))
  await vi.waitFor(() => expect([...topics.keys()].sort()).toEqual([PRESENCE, LOBBY]))
  return {
    stop,
    unsubscribe,
    last: () => seen.at(-1),
    send: (topic: string, payload: unknown) =>
      topics.get(topic)!({ payload: JSON.stringify(payload) } as MqttMessage),
    connection: (status: MqttConnectionStatus) => states.forEach((handler) => handler(status)),
  }
}

describe('MqttTableLobbyClient', () => {
  afterEach(() => vi.restoreAllMocks())

  it('gives the code and the seats, and the new ones at every change', async () => {
    const { last, send } = await follow()
    expect(last()).toEqual({ hubOnline: true, lobby: undefined })

    send(LOBBY, lobby)
    expect(last()).toEqual({ hubOnline: true, lobby })
    send(LOBBY, { joinCode: 'def', seats: [] })
    expect(last()).toEqual({ hubOnline: true, lobby: { joinCode: 'def', seats: [] } })
  })

  it('hides the lobby while the hub is offline', async () => {
    const { last, send } = await follow()
    send(LOBBY, lobby)
    send(PRESENCE, { online: false })
    expect(last()).toEqual({ hubOnline: false })

    send(PRESENCE, { online: true })
    expect(last()).toEqual({ hubOnline: true, lobby })
  })

  it('forgets an old code when the connection drops', async () => {
    const { last, send, connection } = await follow()
    send(LOBBY, lobby)
    connection('offline')
    expect(last()).toEqual({ hubOnline: false })

    connection('connected')
    expect(last()).toEqual({ hubOnline: true, lobby: undefined })
  })

  it('drops malformed messages', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const { last, send } = await follow()
    send(LOBBY, lobby)

    send(LOBBY, { joinCode: '', seats: [] })
    send(LOBBY, { joinCode: 'x', seats: [{ side: 'GREEN', participantId: 'p', displayName: 'n' }] })
    send(LOBBY, { joinCode: 'x', seats: [null] })
    send(PRESENCE, { online: 'no' })
    expect(last()).toEqual({ hubOnline: true, lobby })
    expect(warn).toHaveBeenCalledTimes(4)
  })

  it('stops both subscriptions', async () => {
    const { stop, unsubscribe } = await follow()
    await Promise.resolve()
    stop()
    expect(unsubscribe).toHaveBeenCalledTimes(2)
  })
})
