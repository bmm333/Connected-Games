import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import type { Session } from '@domain/auth/Session'

export type PairDevice = (code: string) => Promise<Session>

export function createPairDevice(
  authRepository: AuthRepository,
  sessionRepository: SessionRepository,
): PairDevice {
  return async (code) => {
    const normalizedCode = code.trim()
    if (normalizedCode.length === 0) {
      throw new Error('Pairing code cannot be empty')
    }

    const session = await authRepository.pairDevice(normalizedCode)
    await sessionRepository.saveSession(session)
    return session
  }
}
