import { describe, expect, it, vi } from 'vitest'
import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import { createGuestSession } from './CreateGuestSessionUseCase'

describe('createGuestSession', () => {
  const session = {
    id: 'guest-session-id',
    kind: 'guest' as const,
    playerId: 'guest-player-id',
    token: { accessToken: 'access-token', refreshToken: 'refresh-token' },
    surface: 'player' as const,
    createdAt: '2026-11-30T10:00:00.000Z',
  }

  it('creates a guest with a normalized nickname and persists its player ID', async () => {
    const authRepository: AuthRepository = {
      createGuestSession: vi.fn().mockResolvedValue(session),
      pairDevice: vi.fn(),
      loginUser: vi.fn(),
      registerUser: vi.fn(),
      refreshToken: vi.fn(),
      getCurrentUser: vi.fn(),
      logout: vi.fn(),
    }
    const sessionRepository: SessionRepository = {
      getStoredSession: vi.fn(),
      saveSession: vi.fn().mockResolvedValue(undefined),
      clearSession: vi.fn(),
    }

    await expect(createGuestSession(authRepository, sessionRepository)('  Player  '))
      .resolves.toEqual(session)

    expect(authRepository.createGuestSession).toHaveBeenCalledWith('Player')
    expect(sessionRepository.saveSession).toHaveBeenCalledWith(session)
  })

  it('rejects a nickname shorter than the Identity contract minimum', async () => {
    const authRepository: AuthRepository = {
      createGuestSession: vi.fn(),
      pairDevice: vi.fn(),
      loginUser: vi.fn(),
      registerUser: vi.fn(),
      refreshToken: vi.fn(),
      getCurrentUser: vi.fn(),
      logout: vi.fn(),
    }
    const sessionRepository: SessionRepository = {
      getStoredSession: vi.fn(),
      saveSession: vi.fn(),
      clearSession: vi.fn(),
    }

    await expect(createGuestSession(authRepository, sessionRepository)(' A '))
      .rejects.toThrow('Nickname must contain between 2 and 24 characters')
    expect(authRepository.createGuestSession).not.toHaveBeenCalled()
  })
})
