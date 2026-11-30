import type { AuthRepository, LoginUserRequest } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import type { Session } from '@domain/auth/Session'

export type LoginUser = (request: LoginUserRequest) => Promise<Session>

export function createLoginUser(
  authRepository: AuthRepository,
  sessionRepository: SessionRepository,
): LoginUser {
  return async (request) => {
    if (request.email.trim().length === 0 || request.password.length === 0) {
      throw new Error('Email and password are required')
    }

    const session = await authRepository.loginUser({
      ...request,
      email: request.email.trim(),
    })
    await sessionRepository.saveSession(session)
    return session
  }
}
