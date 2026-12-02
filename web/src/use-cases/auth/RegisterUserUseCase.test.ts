import { describe, expect, it, vi } from 'vitest'
import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import { createRegisterUser } from './RegisterUserUseCase'

describe('createRegisterUser', () => {
  it('persists the returned authenticated user session', async () => {
    const session = {
      id: 'session-id',
      kind: 'user' as const,
      playerId: 'player-profile-id',
      token: { accessToken: 'access-token', refreshToken: 'refresh-token' },
      surface: 'player' as const,
      createdAt: '2026-11-30T10:00:00.000Z',
    }
    const authRepository: AuthRepository = {
      createGuestSession: vi.fn(),
      pairDevice: vi.fn(),
      loginUser: vi.fn(),
      registerUser: vi.fn().mockResolvedValue(session),
      refreshToken: vi.fn(),
      getCurrentUser: vi.fn(),
      logout: vi.fn(),
    }
    const sessionRepository: SessionRepository = {
      getStoredSession: vi.fn(),
      saveSession: vi.fn().mockResolvedValue(undefined),
      clearSession: vi.fn(),
    }

    await expect(createRegisterUser(authRepository, sessionRepository)({
      displayName: 'Player',
      email: 'player@example.test',
      password: 'a-secure-password',
    })).resolves.toEqual(session)

    expect(sessionRepository.saveSession).toHaveBeenCalledWith(session)
  })
})
