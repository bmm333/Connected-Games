import { describe, expect, it, vi } from 'vitest'
import type { AuthRepository } from '@domain/auth/AuthRepository'
import type { SessionRepository } from '@domain/auth/SessionRepository'
import { createLogoutUser } from './LogoutUserUseCase'

describe('createLogoutUser', () => {
  it('revokes the remote session before clearing the stored session', async () => {
    const calls: string[] = []
    const authRepository = {
      logout: vi.fn(async () => { calls.push('logout') }),
    } satisfies Pick<AuthRepository, 'logout'>
    const sessionRepository = {
      clearSession: vi.fn(async () => { calls.push('clear') }),
    } satisfies Pick<SessionRepository, 'clearSession'>

    await createLogoutUser(authRepository, sessionRepository)()

    expect(calls).toEqual(['logout', 'clear'])
  })

  it('keeps the stored session when remote revocation fails', async () => {
    const authRepository = {
      logout: vi.fn().mockRejectedValue(new Error('Identity is unavailable')),
    } satisfies Pick<AuthRepository, 'logout'>
    const sessionRepository = {
      clearSession: vi.fn(),
    } satisfies Pick<SessionRepository, 'clearSession'>

    await expect(createLogoutUser(authRepository, sessionRepository)())
      .rejects.toThrow('Identity is unavailable')
    expect(sessionRepository.clearSession).not.toHaveBeenCalled()
  })
})
