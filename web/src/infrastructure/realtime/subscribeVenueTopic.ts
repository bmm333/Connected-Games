import type { MqttConnectionStatus } from '@domain/simulator'
import type { MqttClientService } from './MqttClientService'
import type { MqttConnectionOptions, MqttPayload, MqttSubscription } from './MqttMessage'

/** Follows a retained topic of the venue broker, also when the connection comes later or comes back. */
export function subscribeVenueTopic(
  service: MqttClientService,
  connection: MqttConnectionOptions,
  topic: string,
  // Throws when the payload is not valid: the message is dropped.
  onPayload: (payload: MqttPayload) => void,
  onStatus: (status: MqttConnectionStatus) => void,
): () => void {
  let disposed = false
  let subscription: MqttSubscription | undefined
  let subscriptionPending = false

  function onConnectionState(status: MqttConnectionStatus) {
    if (disposed) return
    onStatus(status)
    if (status !== 'connected' || subscription || subscriptionPending) return

    subscriptionPending = true
    void service.subscribe(topic, (message) => {
      try {
        onPayload(message.payload)
      } catch (error) {
        console.warn(`Discarding malformed MQTT message on ${topic}`, error)
      }
    })
      .then((nextSubscription) => {
        if (disposed) {
          void nextSubscription.unsubscribe().catch(() => undefined)
          return
        }
        subscription = nextSubscription
      })
      .catch((error: unknown) => {
        if (!disposed) {
          console.error(`Unable to subscribe to the MQTT topic ${topic}`, error)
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
}
