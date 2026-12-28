import { describe, expect, it, vi } from 'vitest'
import type { Session } from '@domain/auth/Session'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import { createGetStoredSession } from './GetStoredSessionUseCase'

const HOUR = 3_600_000
const ago = (hours: number) => new Date(Date.now() - hours * HOUR).toISOString()

function storedSession(overrides: { kind?: 'guest' | 'user'; createdAt: string; refreshExpiresAt?: string }) {
  const { kind = 'guest', createdAt, refreshExpiresAt } = overrides
  const session: Session = {
    id: 'session-id',
    kind,
    playerId: 'player-id',
    token: { accessToken: 'access-token', refreshToken: 'refresh-token', ...(refreshExpiresAt ? { refreshExpiresAt } : {}) },
    surface: 'player',
    createdAt,
  }
  const repository = {
    getStoredSession: vi.fn().mockResolvedValue(session),
    saveSession: vi.fn(),
    clearSession: vi.fn().mockResolvedValue(undefined),
  } satisfies SessionRepository
  return { session, repository }
}

describe('createGetStoredSession', () => {
  it.each([
    ['whose refresh token is expired', { createdAt: ago(13), refreshExpiresAt: ago(1) }],
    ['of a guest saved without an expiry more than 12 hours ago', { createdAt: ago(13) }],
  ])('drops a session %s', async (_case, options) => {
    const { repository } = storedSession(options)

    await expect(createGetStoredSession(repository)()).resolves.toBeUndefined()
    expect(repository.clearSession).toHaveBeenCalledOnce()
  })

  it.each([
    ['a guest within the 12 hours', { createdAt: ago(11) }],
    ['a user saved without an expiry', { kind: 'user' as const, createdAt: ago(48) }],
    ['a session that can still be renewed', { createdAt: ago(48), refreshExpiresAt: ago(-1) }],
  ])('keeps %s', async (_case, options) => {
    const { session, repository } = storedSession(options)

    await expect(createGetStoredSession(repository)()).resolves.toEqual(session)
    expect(repository.clearSession).not.toHaveBeenCalled()
  })

  it('keeps an expired access-token session so the authenticated fetch can refresh it', async () => {
    const session = {
      id: 'session-id',
      kind: 'guest' as const,
      playerId: 'player-id',
      token: {
        accessToken: 'expired-access-token',
        refreshToken: 'refresh-token',
        expiresAt: '2020-01-01T00:00:00.000Z',
        refreshExpiresAt: '2999-01-01T00:00:00.000Z',
      },
      surface: 'player' as const,
      createdAt: '2020-01-01T00:00:00.000Z',
    }
    const repository: SessionRepository = {
      getStoredSession: vi.fn().mockResolvedValue(session),
      saveSession: vi.fn(),
      clearSession: vi.fn(),
    }

    await expect(createGetStoredSession(repository)()).resolves.toEqual(session)
    expect(repository.clearSession).not.toHaveBeenCalled()
  })
})
