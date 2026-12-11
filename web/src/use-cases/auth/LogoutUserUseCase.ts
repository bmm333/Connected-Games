import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'

export type LogoutUser = () => Promise<void>

export function createLogoutUser(
  authRepository: Pick<AuthRepository, 'logout'>,
  sessionRepository: Pick<SessionRepository, 'clearSession'>,
): LogoutUser {
  return async () => {
    await authRepository.logout()
    await sessionRepository.clearSession()
  }
}
