import { createPlatformKeyValueStore } from '@infrastructure/storage/PlatformKeyValueStore'
import { createPlatformQueryPersister } from '@infrastructure/storage/PlatformQueryPersister'
import {
  createKeyValueStoreUseCases,
  type KeyValueStoreUseCases,
} from '@use-cases/storage/CreateKeyValueStoreUseCases'
import { createAuthDependencies } from '@surfaces/shared/auth-dependencies'
import { createConsoleSessionStore } from '@infrastructure/storage/ConsoleSessionStore'
import { createHttpConsoleAuthApiClient } from '@infrastructure/api/console-auth/HttpConsoleAuthApiClient'
import { createAuthConsoleRepository } from '@infrastructure/api/console-auth/AuthConsoleRepositoryImpl'
import { createIdentityDeviceRepository } from '@infrastructure/api/console-auth/IdentityDeviceRepository'
import { mapConsoleUserSession } from '@infrastructure/api/console-auth/mappers'
import { rolePermissionService } from '@infrastructure/auth/RolePermissionServiceImpl'
import { createLoginWithRoleUseCase } from '@use-cases/console-auth/LoginWithRoleUseCase'
import { createLogoutUseCase } from '@use-cases/console-auth/LogoutUseCase'
import { createGetUserPermissionsUseCase } from '@use-cases/console-auth/GetUserPermissionsUseCase'
import { createValidateRouteAccessUseCase } from '@use-cases/console-auth/ValidateRouteAccessUseCase'
import type { UserSession } from '@domain/console/auth/UserSession'
import { createMatchSimulatorUseCase } from '@use-cases/simulator/MatchSimulatorUseCase'
import { createCommunicationServices } from '@infrastructure/communication/createCommunicationServices'
import { createAuthenticatedFetch } from '@infrastructure/api/AuthenticatedFetch'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { createUuidV7, type MatchRestClient, type MatchSseClient, type TableLobbyClient } from '@domain/simulator'
import { createMqttClientService } from '@infrastructure/realtime/MqttClientService'
import { createMqttTableCommandPublisher } from '@infrastructure/realtime/MqttTableCommandPublisher'
import { createMqttTableLobbyClient } from '@infrastructure/realtime/MqttTableLobbyClient'
import { createMqttTableStatusClient } from '@infrastructure/realtime/MqttTableStatusClient'
import { buildVenueConfig, communicationConfig, type VenueBrokerConfig } from '@shared/communication/config'
import {
  createTableCommandUseCase,
  type TableCommandUseCase,
} from '@use-cases/simulator/TableCommandUseCase'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'

export interface ConsoleDependencies {
  storage: KeyValueStoreUseCases
  queryPersister: ReturnType<typeof createPlatformQueryPersister>
  auth: ReturnType<typeof createAuthDependencies>
  simulator: ReturnType<typeof createMatchSimulatorUseCase>
  catalog: SimulatorCatalogRepository
  matches: MatchRestClient
  stats: StatsRepository
  tournaments: TournamentRepository
  consoleAuth: {
    sessionStore: ReturnType<typeof createConsoleSessionStore>
    login: ReturnType<typeof createLoginWithRoleUseCase>
    logout: ReturnType<typeof createLogoutUseCase>
    getPermissions: ReturnType<typeof createGetUserPermissionsUseCase>
    validateRouteAccess: ReturnType<typeof createValidateRouteAccessUseCase>
    rolePermissionService: typeof rolePermissionService
    getCurrentSession: () => Promise<UserSession | undefined>
  }
  identityDevices: ReturnType<typeof createIdentityDeviceRepository>
  // Present only when the console knows its venue broker (config.json on the hub, or VITE_VENUE_*)
  venueCommands?: {
    readonly venueId: string
    readonly commands: TableCommandUseCase
    readonly status: MatchSseClient
    readonly lobbies: TableLobbyClient
    readonly playerUrl?: string
  }
}

function createVenueCommands(
  venue: VenueBrokerConfig | undefined,
): ConsoleDependencies['venueCommands'] {
  if (!venue) return undefined
  // One connection as the console user: it writes the commands and reads the status and the lobbies
  const mqtt = createMqttClientService()
  const connection = {
    url: venue.mqttUrl,
    clientId: `connected-games-console-${createUuidV7()}`,
    username: venue.username,
    password: venue.password,
  }
  return {
    venueId: venue.venueId,
    commands: createTableCommandUseCase(createMqttTableCommandPublisher(mqtt, connection)),
    status: createMqttTableStatusClient(mqtt, connection, venue.venueId),
    lobbies: createMqttTableLobbyClient(mqtt, connection, venue.venueId),
    playerUrl: communicationConfig.playerUrl,
  }
}

export function createConsoleDependencies(
  venue: VenueBrokerConfig | undefined = buildVenueConfig,
): ConsoleDependencies {
  const platformStore = createPlatformKeyValueStore()
  const consoleSessionStore = createConsoleSessionStore()
  const consoleAuthApiClient = createHttpConsoleAuthApiClient()
  const authenticatedFetch = createAuthenticatedFetch({
    getSession: () => consoleSessionStore.get(),
    async refreshToken(refreshToken) {
      return mapConsoleUserSession(
        await consoleAuthApiClient.refreshToken(refreshToken),
      ).token
    },
    saveSession: (session) => consoleSessionStore.save(session, true),
    onUnauthorized() {
      void consoleSessionStore.clear()
    },
  })
  const consoleAuthRepository = createAuthConsoleRepository(
    consoleAuthApiClient,
    consoleSessionStore,
    authenticatedFetch,
  )
  const communication = createCommunicationServices(undefined, authenticatedFetch)
  const identityDevices = createIdentityDeviceRepository(authenticatedFetch)

  return {
    storage: createKeyValueStoreUseCases(platformStore),
    queryPersister: createPlatformQueryPersister(
      platformStore,
      'PARTITA_QUERY_CACHE_CONSOLE_V1',
    ),
    auth: createAuthDependencies(platformStore),
    simulator: createMatchSimulatorUseCase(
      communication.catalog,
      communication.matchEvents,
    ),
    catalog: communication.catalog,
    matches: communication.matches,
    stats: communication.stats,
    tournaments: communication.tournaments,
    consoleAuth: {
      sessionStore: consoleSessionStore,
      login: createLoginWithRoleUseCase(
        consoleAuthRepository,
        consoleSessionStore,
      ),
      logout: createLogoutUseCase(consoleAuthRepository, consoleSessionStore),
      getPermissions: createGetUserPermissionsUseCase(consoleSessionStore),
      validateRouteAccess: createValidateRouteAccessUseCase(
        consoleSessionStore,
        rolePermissionService,
      ),
      rolePermissionService,
      getCurrentSession: () => consoleAuthRepository.getCurrentSession(),
    },
    identityDevices,
    venueCommands: createVenueCommands(venue),
  }
}
