import type { SessionRepository } from '@domain/auth/SessionRepository'
import type { Session } from '@domain/auth/Session'

export type GetStoredSession = () => Promise<Session | undefined>

export function createGetStoredSession(
  sessionRepository: SessionRepository,
): GetStoredSession {
  return async () => {
    return sessionRepository.getStoredSession()
  }
}
