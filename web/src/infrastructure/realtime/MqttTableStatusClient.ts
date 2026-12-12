import type { MatchSseClient, MqttConnectionStatus } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'
import type { MqttClientService } from './MqttClientService'
import type { MqttConnectionOptions, MqttMessage, MqttSubscription } from './MqttMessage'
import { parseMatch } from './MqttEventParser'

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
    subscribe(tableId, onMatch, onStatus) {
      const topic = communicationRoutes.mqttTableStatus(venueId, tableId)
      let disposed = false
      let subscription: MqttSubscription | undefined
      let subscriptionPending = false

      function handleMessage(message: MqttMessage) {
        try {
          const match = parseMatch(message.payload)
          if (match.venueId !== venueId || match.tableId !== tableId) return
          onMatch(match)
        } catch (error) {
          console.warn('Discarding malformed MQTT table status', error)
        }
      }

      function onConnectionState(status: MqttConnectionStatus) {
        if (disposed) return
        onStatus(STREAM_STATUS[status])
        if (status !== 'connected' || subscription || subscriptionPending) return

        subscriptionPending = true
        void service.subscribe(topic, handleMessage)
          .then((nextSubscription) => {
            if (disposed) {
              void nextSubscription.unsubscribe().catch(() => undefined)
              return
            }
            subscription = nextSubscription
          })
          .catch((error: unknown) => {
            if (!disposed) {
              console.error('Unable to subscribe to MQTT table status', error)
              onStatus('error')
            }
          })
          .finally(() => {
            subscriptionPending = false
          })
      }

      const unsubscribeConnectionState = service.subscribeConnectionState(onConnectionState)
      if (service.isConnected()) onConnectionState('connected')

      void service.connect(connection).catch((error: unknown) => {
        if (!disposed) {
          console.error('Unable to connect to the venue MQTT broker', error)
          onStatus('error')
        }
      })

      return () => {
        disposed = true
        unsubscribeConnectionState()
        void subscription?.unsubscribe().catch(() => undefined)
      }
    },
  }
}
