import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import type { Session } from '@domain/auth/Session'

export type CreateGuestSession = (nickname: string) => Promise<Session>

export function createGuestSession(
  authRepository: AuthRepository,
  sessionRepository: SessionRepository,
): CreateGuestSession {
  return async (nickname) => {
    const normalizedNickname = nickname.trim()
    if (normalizedNickname.length < 2 || normalizedNickname.length > 24) {
      throw new Error('Nickname must contain between 2 and 24 characters')
    }

    const session = await authRepository.createGuestSession(normalizedNickname)
    await sessionRepository.saveSession(session)
    return session
  }
}
