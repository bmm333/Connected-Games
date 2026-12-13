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
import {
  createUuidV7,
  type MatchEventPublisher,
  type MatchRestClient,
  type MatchSseClient,
} from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'

export interface KioskDependencies {
  storage: KeyValueStoreUseCases
  queryPersister: ReturnType<typeof createPlatformQueryPersister>
  auth: ReturnType<typeof createAuthDependencies>
  matches: MatchRestClient & MatchSseClient
  matchEvents: MatchEventPublisher
  stats: StatsRepository
  tournaments: TournamentRepository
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
  const rest = communication.matches
  // Live updates come from the venue broker; match details and timelines stay on REST.
  const matches: MatchRestClient & MatchSseClient = venue
    ? {
      getCurrentMatch: (tableId) => rest.getCurrentMatch(tableId),
      getMatch: (matchId) => rest.getMatch(matchId),
      getMatchTimeline: (matchId) => rest.getMatchTimeline(matchId),
      subscribe: createMqttTableStatusClient(
        createMqttClientService(),
        {
          url: venue.mqttUrl,
          clientId: `connected-games-kiosk-${createUuidV7()}`,
          username: venue.username,
          password: venue.password,
        },
        venue.venueId,
      ).subscribe,
    }
    : rest

  return {
    storage: createKeyValueStoreUseCases(platformStore),
    queryPersister: createPlatformQueryPersister(
      platformStore,
      'PARTITA_QUERY_CACHE_KIOSK_V1',
    ),
    auth: createAuthDependencies(platformStore),
    matches,
    matchEvents: communication.matchEvents,
    stats: communication.stats,
    tournaments: communication.tournaments,
  }
}
