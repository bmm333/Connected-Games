import { describe, expect, it, vi } from 'vitest'
import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import { createLoginUser } from './LoginUserUseCase'

describe('createLoginUser', () => {
  const session = {
    id: 'session-id',
    kind: 'user' as const,
    playerId: 'player-id',
    token: { accessToken: 'access-token', refreshToken: 'refresh-token' },
    surface: 'player' as const,
    createdAt: '2026-11-30T10:00:00.000Z',
  }

  it('normalizes the email and persists the returned Identity session', async () => {
    const authRepository: AuthRepository = {
      createGuestSession: vi.fn(),
      pairDevice: vi.fn(),
      loginUser: vi.fn().mockResolvedValue(session),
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

    await expect(createLoginUser(authRepository, sessionRepository)({
      email: ' player@example.test ',
      password: 'secret',
    })).resolves.toEqual(session)

    expect(authRepository.loginUser).toHaveBeenCalledWith({
      email: 'player@example.test',
      password: 'secret',
    })
    expect(sessionRepository.saveSession).toHaveBeenCalledWith(session)
  })

  it('rejects empty credentials without calling Identity', async () => {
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

    await expect(createLoginUser(authRepository, sessionRepository)({
      email: '  ',
      password: '',
    })).rejects.toThrow('Email and password are required')
    expect(authRepository.loginUser).not.toHaveBeenCalled()
  })
})
