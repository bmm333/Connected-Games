import type { MatchSseClient } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'
import type { MqttClientService } from './MqttClientService'
import type { MqttConnectionOptions } from './MqttMessage'
import { parseMatch } from './MqttEventParser'
import { subscribeVenueTopic } from './subscribeVenueTopic'

const STREAM_STATUS = {
  offline: 'disconnected',
  connecting: 'connecting',
  connected: 'connected',
  reconnecting: 'retrying',
  error: 'error',
} as const

// The hub publishes the TableStatus of every table, retained, on the venue broker:
// a screen gets the current match as soon as it subscribes, also without internet.
export function createMqttTableStatusClient(
  service: MqttClientService,
  connection: MqttConnectionOptions,
  venueId: string,
): MatchSseClient {
  return {
    subscribe: (tableId, onMatch, onStatus) => subscribeVenueTopic(
      service,
      connection,
      communicationRoutes.mqttTableStatus(venueId, tableId),
      (payload) => {
        const match = parseMatch(payload)
        if (match.venueId === venueId && match.tableId === tableId) onMatch(match)
      },
      (status) => onStatus(STREAM_STATUS[status]),
    ),
  }
}
