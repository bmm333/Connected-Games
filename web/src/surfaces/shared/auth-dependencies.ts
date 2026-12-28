import { createAuthRepository } from '@infrastructure/api/AuthRepository'
import { createQrScannerRepository } from '@infrastructure/qr/QrScannerRepository'
import { createSessionRepository } from '@infrastructure/storage/SessionRepository'
import { createPlatformKeyValueStore } from '@infrastructure/storage/PlatformKeyValueStore'
import { createSessionAuthenticatedFetch } from '@infrastructure/communication/createSessionAuthenticatedFetch'
import { createGuestSession } from '@use-cases/auth/CreateGuestSessionUseCase'
import { createLoginUser } from '@use-cases/auth/LoginUserUseCase'
import { createGetStoredSession } from '@use-cases/auth/GetStoredSessionUseCase'
import { createPairDevice } from '@use-cases/auth/PairDeviceUseCase'
import { createRegisterUser } from '@use-cases/auth/RegisterUserUseCase'
import { createLogoutUser } from '@use-cases/auth/LogoutUserUseCase'
import type { KeyValueStore } from '@domain/storage/KeyValueStore'

/**
 * @param sharedStore — optional KV store to reuse instead of creating a
 *   redundant second instance. When omitted a fresh store is created so
 *   call-sites that do not have one yet keep working.
 * @param authenticatedFetch — the one of the other clients of the surface. A refresh token works
 *   once, and Identity ends the session when it comes back: two fetches must not renew it on their own.
 */
export function createAuthDependencies(
  sharedStore?: KeyValueStore,
  authenticatedFetch?: typeof fetch,
) {
  const store = sharedStore ?? createPlatformKeyValueStore()
  const sessionRepository = createSessionRepository(store)
  const authRepository = createAuthRepository(
    undefined,
    fetch,
    authenticatedFetch ?? createSessionAuthenticatedFetch(store),
  )

  return {
    scanner: createQrScannerRepository(),
    createGuestSession: createGuestSession(
      authRepository,
      sessionRepository,
    ),
    loginUser: createLoginUser(authRepository, sessionRepository),
    pairDevice: createPairDevice(authRepository, sessionRepository),
    registerUser: createRegisterUser(authRepository, sessionRepository),
    getStoredSession: createGetStoredSession(sessionRepository),
    getCurrentUser: () => authRepository.getCurrentUser(),
    logout: createLogoutUser(authRepository, sessionRepository),
  }
}
