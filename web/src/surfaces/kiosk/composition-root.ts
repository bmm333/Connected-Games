import { createPlatformKeyValueStore } from '@infrastructure/storage/PlatformKeyValueStore'
import { createPlatformQueryPersister } from '@infrastructure/storage/PlatformQueryPersister'
import {
  createKeyValueStoreUseCases,
  type KeyValueStoreUseCases,
} from '@use-cases/storage/CreateKeyValueStoreUseCases'
import { createAuthDependencies } from '@surfaces/shared/auth-dependencies'
import { createCommunicationServices } from '@infrastructure/communication/createCommunicationServices'
import { createSessionAuthenticatedFetch } from '@infrastructure/communication/createSessionAuthenticatedFetch'
import { createMqttClientService } from '@infrastructure/realtime/MqttClientService'
import { createMqttTableStatusClient } from '@infrastructure/realtime/MqttTableStatusClient'
import { communicationConfig } from '@shared/communication/config'
import { createUuidV7, type MatchSseClient } from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'

export interface KioskDependencies {
  storage: KeyValueStoreUseCases
  queryPersister: ReturnType<typeof createPlatformQueryPersister>
  auth: ReturnType<typeof createAuthDependencies>
  matches: MatchSseClient
  stats: StatsRepository
}

export function createKioskDependencies(): KioskDependencies {
  const platformStore = createPlatformKeyValueStore()
  const communication = createCommunicationServices(
    undefined,
    createSessionAuthenticatedFetch(platformStore),
  )
  const venue = communicationConfig.useMocks ? undefined : communicationConfig.venue
  // shortcut: the venue broker is chosen at build time, with no runtime fallback to SSE;
  // add one if a kiosk must also work where no hub is installed.
  const matches = venue
    ? createMqttTableStatusClient(
      createMqttClientService(),
      {
        url: venue.mqttUrl,
        clientId: `connected-games-kiosk-${createUuidV7()}`,
        username: venue.username,
        password: venue.password,
      },
      venue.venueId,
    )
    : communication.matches

  return {
    storage: createKeyValueStoreUseCases(platformStore),
    queryPersister: createPlatformQueryPersister(
      platformStore,
      'PARTITA_QUERY_CACHE_KIOSK_V1',
    ),
    auth: createAuthDependencies(platformStore),
    matches,
    stats: communication.stats,
  }
}
