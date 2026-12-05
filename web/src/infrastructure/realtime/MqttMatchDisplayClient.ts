import type { MatchMqttClient, MatchStreamStatus } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'
import type { MqttClientService } from './MqttClientService'
import type { MqttConnectionOptions, MqttMessage, MqttSubscription } from './MqttMessage'
import { parseMatchDisplayEvent } from './MqttEventParser'

function toStreamStatus(
  status: 'offline' | 'connecting' | 'connected' | 'reconnecting' | 'error',
): MatchStreamStatus {
  switch (status) {
    case 'offline': return 'disconnected'
    case 'connecting': return 'connecting'
    case 'connected': return 'connected'
    case 'reconnecting': return 'retrying'
    case 'error': return 'error'
  }
}

export function createMqttMatchDisplayClient(
  service: MqttClientService,
  connection: MqttConnectionOptions,
): MatchMqttClient {
  return {
    subscribe(match, onMatch, onStatus) {
      const topic = communicationRoutes.mqttMatchEvents(
        match.venueId,
        match.tableId,
        match.id,
      )
      let disposed = false
      let subscription: MqttSubscription | undefined
      let subscriptionPending = false
      let currentMatch = match
      const handledEventIds = new Set<string>()

      function handleMessage(message: MqttMessage) {
        try {
          const event = parseMatchDisplayEvent(message.payload)
          if (event.venueId !== match.venueId ||
            event.tableId !== match.tableId ||
            event.matchId !== match.id ||
            handledEventIds.has(event.eventId)) {
            return
          }
          handledEventIds.add(event.eventId)

          if (event.type === 'MatchStarted') {
            if (currentMatch.status !== 'WAITING') return
            currentMatch = {
              ...currentMatch,
              status: 'IN_PROGRESS',
              mode: event.payload.mode,
              pointsToWin: event.payload.pointsToWin,
              gameTypeId: event.payload.gameTypeId,
              ...(event.payload.tournamentMatchId
                ? { tournamentMatchId: event.payload.tournamentMatchId }
                : {}),
              sides: event.payload.sides.map((side) => ({ ...side, score: 0 })),
              startedAt: event.occurredAt,
            }
          } else if (event.type === 'GoalScored') {
            if (currentMatch.status !== 'IN_PROGRESS') return
            currentMatch = {
              ...currentMatch,
              sides: currentMatch.sides.map((side) => ({
                ...side,
                score: side.score + (side.side === event.payload.side ? 1 : 0),
              })),
            }
          } else {
            currentMatch = {
              ...currentMatch,
              status: event.payload.reason === 'CANCELLED' ? 'CANCELLED' : 'COMPLETED',
              sides: currentMatch.sides.map((side) => ({
                ...side,
                score: event.payload.finalScore.find((score) => score.side === side.side)?.score ?? side.score,
              })),
              ...(event.payload.winnerSide ? { winnerSide: event.payload.winnerSide } : {}),
              endedAt: event.occurredAt,
            }
          }
          onMatch(currentMatch)
        } catch (error) {
          console.warn('Discarding malformed MQTT match display event', error)
        }
      }

      function onConnectionState(status: Parameters<typeof toStreamStatus>[0]) {
        if (disposed) return
        onStatus(toStreamStatus(status))
        if (status !== 'connected' || subscription || subscriptionPending) return

        subscriptionPending = true
        void service.subscribe(topic, handleMessage)
          .then((nextSubscription) => {
            if (disposed) {
              void nextSubscription.unsubscribe().catch((error: unknown) => {
                console.warn('Unable to unsubscribe from MQTT match display topic', error)
              })
              return
            }
            subscription = nextSubscription
            onStatus('connected')
          })
          .catch((error: unknown) => {
            if (!disposed) {
              console.error('Unable to subscribe to MQTT match display topic', error)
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
          console.error('Unable to connect MQTT match display', error)
          onStatus('error')
        }
      })

      return () => {
        disposed = true
        unsubscribeConnectionState()
        if (subscription) {
          void subscription.unsubscribe().catch((error: unknown) => {
            console.warn('Unable to unsubscribe from MQTT match display topic', error)
          })
        }
      }
    },
  }
}
