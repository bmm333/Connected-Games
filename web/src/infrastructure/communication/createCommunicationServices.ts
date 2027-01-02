import { createUuidV7 } from '@domain/simulator'
import { createCatalogRepository } from '@infrastructure/api/CatalogRepository'
import { createDeviceRepository } from '@infrastructure/api/DeviceRepository'
import { createMatchRestClient } from '@infrastructure/api/MatchRestClient'
import { createMonitoringRepository } from '@infrastructure/api/MonitoringRepository'
import { createStatsRepository } from '@infrastructure/api/StatsRepository'
import { createTournamentRepository } from '@infrastructure/api/TournamentRepository'
import { createMockCommunicationServices } from '@infrastructure/mock/MockCommunicationServices'
import { createMqttClientService } from '@infrastructure/realtime/MqttClientService'
import { createMqttMatchEventPublisher } from '@infrastructure/realtime/MqttMatchEventPublisher'
import { createMqttMatchDisplayClient } from '@infrastructure/realtime/MqttMatchDisplayClient'
import { createMatchSseClient } from '@infrastructure/realtime/MatchSseClient'
import {
  apiUrl,
  communicationConfig,
  communicationRoutes,
  identityApiUrl,
  type CommunicationConfig,
} from '@shared/communication/config'
import { createRetryingFetch } from '@shared/communication/retryingFetch'
import type { CommunicationServices } from '@domain/simulator'

export function createCommunicationServices(
  config: CommunicationConfig = communicationConfig,
  authenticatedFetch?: typeof fetch,
  publicFetch: typeof fetch = createRetryingFetch(),
): CommunicationServices {
  if (config.useMocks) return createMockCommunicationServices()
  if (!authenticatedFetch) {
    throw new Error('An authenticated fetch implementation is required in real mode')
  }

  const mqttUrl = config.mqttUrl
  const mqttClient = createMqttClientService()
  const mqttConnection = {
    url: mqttUrl ?? '',
    clientId: `connected-games-${createUuidV7()}`,
  }
  const matchEvents = createMqttMatchEventPublisher(mqttClient, {
    ...mqttConnection,
  })
  const matchDisplay = createMqttMatchDisplayClient(mqttClient, mqttConnection)
  const retryingFetch = createRetryingFetch({ fetcher: authenticatedFetch })

  return {
    catalog: createCatalogRepository(
      apiUrl(config.apiBaseUrl, communicationRoutes.catalog),
      retryingFetch,
      publicFetch,
    ),
    // Reading a match is public: a session that is over must not hide the score of a table.
    matches: {
      ...createMatchRestClient(config.apiBaseUrl, publicFetch),
      ...createMatchSseClient(config.sseUrl ?? config.apiBaseUrl),
    },
    matchDisplay,
    stats: createStatsRepository(
      apiUrl(config.apiBaseUrl, communicationRoutes.stats),
      retryingFetch,
    ),
    tournaments: createTournamentRepository(
      apiUrl(config.apiBaseUrl, communicationRoutes.tournament),
      retryingFetch,
    ),
    monitoring: createMonitoringRepository(
      apiUrl(config.apiBaseUrl, communicationRoutes.match),
      retryingFetch,
    ),
    devices: createDeviceRepository(
      identityApiUrl(import.meta.env, config.apiBaseUrl),
      retryingFetch,
    ),
    matchEvents: mqttUrl
      ? matchEvents
      : {
        ...matchEvents,
        async connect() {
          throw new Error('VITE_MQTT_URL is required when VITE_USE_MOCKS=false')
        },
      },
  }
}
