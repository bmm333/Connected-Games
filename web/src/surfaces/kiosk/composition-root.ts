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
import { buildVenueConfig, type VenueBrokerConfig } from '@shared/communication/config'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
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
  catalog: SimulatorCatalogRepository
  // The venue of this kiosk, from config.json on the hub or VITE_VENUE_ID.
  venueId?: string
  matches: MatchRestClient & MatchSseClient
  matchEvents: MatchEventPublisher
  stats: StatsRepository
  tournaments: TournamentRepository
}

export function createKioskDependencies(
  venue: VenueBrokerConfig | undefined = buildVenueConfig,
): KioskDependencies {
  const platformStore = createPlatformKeyValueStore()
  const authenticatedFetch = createSessionAuthenticatedFetch(platformStore)
  const communication = createCommunicationServices(undefined, authenticatedFetch)
  // shortcut: with a venue the live score comes only from its broker, with no fallback to SSE;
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
    auth: createAuthDependencies(platformStore, authenticatedFetch),
    catalog: communication.catalog,
    venueId: venue?.venueId,
    matches,
    matchEvents: communication.matchEvents,
    stats: communication.stats,
    tournaments: communication.tournaments,
  }
}
