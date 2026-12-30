import type { TableLobby, TableLobbyClient } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'
import type { MqttClientService } from './MqttClientService'
import type { MqttConnectionOptions, MqttPayload } from './MqttMessage'
import { subscribeVenueTopic } from './subscribeVenueTopic'

function parseObject(payload: MqttPayload): Record<string, unknown> {
  const value: unknown = typeof payload === 'string' ? JSON.parse(payload) : payload
  if (typeof value !== 'object' || value === null) throw new Error('Invalid MQTT payload: expected an object')
  return value as Record<string, unknown>
}

function parseLobby(payload: MqttPayload): TableLobby {
  const { joinCode, seats } = parseObject(payload)
  if (typeof joinCode !== 'string' || joinCode === '' || joinCode.length > 64 || !Array.isArray(seats)) {
    throw new Error('Invalid table lobby')
  }
  return {
    joinCode,
    seats: seats.map((seat: Record<string, unknown> | null) => {
      if ((seat?.side !== 'RED' && seat?.side !== 'BLUE') ||
        typeof seat.participantId !== 'string' || typeof seat.displayName !== 'string') {
        throw new Error('Invalid seat in the table lobby')
      }
      return { side: seat.side, participantId: seat.participantId, displayName: seat.displayName }
    }),
  }
}

/** The lobby of a table and the presence of its hub (ADR026), both retained on the venue broker. */
export function createMqttTableLobbyClient(
  service: MqttClientService,
  connection: MqttConnectionOptions,
  venueId: string,
): TableLobbyClient {
  return {
    subscribe(tableId, onState) {
      let connected = false
      let hubOnline = true
      let lobby: TableLobby | undefined
      const emit = () => onState(connected && hubOnline ? { hubOnline: true, lobby } : { hubOnline: false })

      const stopLobby = subscribeVenueTopic(
        service,
        connection,
        communicationRoutes.mqttTableLobby(venueId, tableId),
        (payload) => {
          lobby = parseLobby(payload)
          emit()
        },
        (status) => {
          connected = status === 'connected'
          if (!connected) {
            // The broker sends both again at the next connection: the code of before would be old.
            lobby = undefined
            hubOnline = true
          }
          emit()
        },
      )
      const stopPresence = subscribeVenueTopic(
        service,
        connection,
        communicationRoutes.mqttHubPresence(venueId),
        (payload) => {
          const { online } = parseObject(payload)
          if (typeof online !== 'boolean') throw new Error('Invalid hub presence')
          hubOnline = online
          emit()
        },
        () => undefined,
      )

      return () => {
        stopLobby()
        stopPresence()
      }
    },
  }
}
