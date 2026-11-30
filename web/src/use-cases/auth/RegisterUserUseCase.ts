import type { AuthRepository, RegisterUserRequest } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import type { Session } from '@domain/auth/Session'

export type RegisterUser = (request: RegisterUserRequest) => Promise<Session>

export function createRegisterUser(
  authRepository: AuthRepository,
  sessionRepository: SessionRepository,
): RegisterUser {
  return async (request) => {
    const session = await authRepository.registerUser(request)
    await sessionRepository.saveSession(session)
    return session
  }
}
