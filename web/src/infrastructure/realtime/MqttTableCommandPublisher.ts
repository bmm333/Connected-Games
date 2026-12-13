import type { TableCommandPublisher } from '@domain/simulator'
import { communicationRoutes } from '@shared/communication/config'
import type { MqttClientService } from './MqttClientService'
import type { MqttConnectionOptions } from './MqttMessage'

export function createMqttTableCommandPublisher(
  service: MqttClientService,
  connection: MqttConnectionOptions,
): TableCommandPublisher {
  return {
    connect: () => service.connect(connection),
    // QoS 1 retries with the same commandId; never retained, or the hub ignores the command
    send: (venueId, tableId, command) => service.publish(
      communicationRoutes.mqttTableCommands(venueId, tableId),
      JSON.stringify(command),
      { qos: 1, retain: false },
    ),
  }
}
