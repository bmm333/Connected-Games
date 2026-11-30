import { describe, expect, it, vi } from 'vitest'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import { createGetStoredSession } from './GetStoredSessionUseCase'

describe('createGetStoredSession', () => {
  it('keeps an expired access-token session so the authenticated fetch can refresh it', async () => {
    const session = {
      id: 'session-id',
      kind: 'guest' as const,
      playerId: 'player-id',
      token: {
        accessToken: 'expired-access-token',
        refreshToken: 'refresh-token',
        expiresAt: '2020-01-01T00:00:00.000Z',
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
