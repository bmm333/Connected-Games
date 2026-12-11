import { createPlatformKeyValueStore } from '@infrastructure/storage/PlatformKeyValueStore'
import { createPlatformQueryPersister } from '@infrastructure/storage/PlatformQueryPersister'
import {
  createKeyValueStoreUseCases,
  type KeyValueStoreUseCases,
} from '@use-cases/storage/CreateKeyValueStoreUseCases'
import { createAuthDependencies } from '@surfaces/shared/auth-dependencies'
import { createCommunicationServices } from '@infrastructure/communication/createCommunicationServices'
import { createSessionAuthenticatedFetch } from '@infrastructure/communication/createSessionAuthenticatedFetch'
import type { MatchSseClient } from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { MatchEventPublisher } from '@domain/simulator/MatchEvent'

export interface KioskDependencies {
  storage: KeyValueStoreUseCases
  queryPersister: ReturnType<typeof createPlatformQueryPersister>
  auth: ReturnType<typeof createAuthDependencies>
  matches: MatchSseClient
  stats: StatsRepository
  tournaments: TournamentRepository
  matchEvents: MatchEventPublisher
}

export function createKioskDependencies(): KioskDependencies {
  const platformStore = createPlatformKeyValueStore()
  const communication = createCommunicationServices(
    undefined,
    createSessionAuthenticatedFetch(platformStore),
  )

  return {
    storage: createKeyValueStoreUseCases(platformStore),
    queryPersister: createPlatformQueryPersister(
      platformStore,
      'PARTITA_QUERY_CACHE_KIOSK_V1',
    ),
    auth: createAuthDependencies(platformStore),
    matches: communication.matches,
    stats: communication.stats,
    tournaments: communication.tournaments,
    matchEvents: communication.matchEvents,
  }
}
