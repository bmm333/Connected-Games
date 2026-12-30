import { createPlatformKeyValueStore } from '@infrastructure/storage/PlatformKeyValueStore'
import { createPlatformQueryPersister } from '@infrastructure/storage/PlatformQueryPersister'
import { createCommunicationServices } from '@infrastructure/communication/createCommunicationServices'
import { createSessionAuthenticatedFetch } from '@infrastructure/communication/createSessionAuthenticatedFetch'
import {
  createKeyValueStoreUseCases,
  type KeyValueStoreUseCases,
} from '@use-cases/storage/CreateKeyValueStoreUseCases'
import {
  createResolveTableByCode,
  type ResolveTableByCode,
} from '@use-cases/catalog/ResolveTableByCode'
import { createAuthDependencies } from '@surfaces/shared/auth-dependencies'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { MatchRestClient, MatchSseClient, SeatClient } from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'

export interface PlayerDependencies {
  storage: KeyValueStoreUseCases
  queryPersister: ReturnType<typeof createPlatformQueryPersister>
  auth: ReturnType<typeof createAuthDependencies>
  catalog: {
    resolveTableByCode: ResolveTableByCode
    listVenues: SimulatorCatalogRepository['listVenues']
    listTables: SimulatorCatalogRepository['listTables']
    listGameTypes: SimulatorCatalogRepository['listGameTypes']
  }
  matches: MatchRestClient & MatchSseClient
  seats: SeatClient
  stats: StatsRepository
}

export function createPlayerDependencies(): PlayerDependencies {
  const platformStore = createPlatformKeyValueStore()
  const authenticatedFetch = createSessionAuthenticatedFetch(platformStore)
  const communication = createCommunicationServices(undefined, authenticatedFetch)

  return {
    storage: createKeyValueStoreUseCases(platformStore),
    queryPersister: createPlatformQueryPersister(
      platformStore,
      'PARTITA_QUERY_CACHE_V1',
    ),
    auth: createAuthDependencies(platformStore, authenticatedFetch),
    catalog: {
      resolveTableByCode: createResolveTableByCode(communication.catalog),
      listVenues: () => communication.catalog.listVenues(),
      listTables: (venueId: string) => communication.catalog.listTables(venueId),
      listGameTypes: () => communication.catalog.listGameTypes(),
    },
    matches: communication.matches,
    seats: communication.seats,
    stats: communication.stats,
  }
}

/**
 * Lazy singleton — avoids creating multiple independent dependency trees
 * when several modules import the composition root at the top level.
 */
let _playerInstance: PlayerDependencies | undefined
export function getPlayerDependencies(): PlayerDependencies {
  return (_playerInstance ??= createPlayerDependencies())
}
