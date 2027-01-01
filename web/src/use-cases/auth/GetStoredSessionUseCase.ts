import type { SessionRepository } from '@domain/auth/SessionRepository'
import { isSessionOver, type Session } from '@domain/auth/Session'

export type GetStoredSession = () => Promise<Session | undefined>

export function createGetStoredSession(
  sessionRepository: SessionRepository,
): GetStoredSession {
  return async () => {
    const session = await sessionRepository.getStoredSession()
    if (session === undefined || !isSessionOver(session)) return session
    await sessionRepository.clearSession()
    return undefined
  }
}
