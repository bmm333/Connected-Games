import { describe, expect, it, vi } from 'vitest'
import { createAuthRepository } from './AuthRepository'

describe('AuthRepository', () => {
  it('logs a user in through the public Identity sessions endpoint', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        id: 'session-id',
        kind: 'USER',
        accessToken: 'access-token',
        expiresAt: '2026-11-30T12:00:00.000Z',
        refreshToken: 'refresh-token',
        refreshExpiresAt: '2026-12-30T12:00:00.000Z',
        user: {
          id: 'user-id',
          email: 'player@example.test',
          displayName: 'Player',
          playerId: 'player-profile-id',
          roles: [{ role: 'PLAYER' }],
        },
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createAuthRepository(
      'https://identity.example.test/api/identity',
      fetcher,
    )

    const session = await repository.loginUser({
      email: 'player@example.test',
      password: 'a-secure-password',
    })

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected an Identity Request')
    expect(request.url).toBe('https://identity.example.test/api/identity/sessions')
    expect(request.method).toBe('POST')
    await expect(request.clone().json()).resolves.toEqual({
      email: 'player@example.test',
      password: 'a-secure-password',
    })
    expect(session).toMatchObject({
      id: 'session-id',
      kind: 'user',
      playerId: 'player-profile-id',
      token: {
        accessToken: 'access-token',
        refreshToken: 'refresh-token',
      },
    })
  })

  it('uses the Identity contract and maps the user player ID from registration', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        id: 'session-id',
        kind: 'USER',
        accessToken: 'access-token',
        expiresAt: '2026-11-30T12:00:00.000Z',
        refreshToken: 'refresh-token',
        refreshExpiresAt: '2026-12-30T12:00:00.000Z',
        user: {
          id: 'user-id',
          email: 'player@example.test',
          displayName: 'Player',
          playerId: 'player-profile-id',
          roles: [{ role: 'PLAYER' }],
        },
      }), {
        status: 201,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createAuthRepository(
      'https://identity.example.test/api/identity',
      fetcher,
    )

    const session = await repository.registerUser({
      displayName: 'Player',
      email: 'player@example.test',
      password: 'a-secure-password',
    })

    expect(fetcher).toHaveBeenCalledOnce()
    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected an Identity Request')
    expect(request.url).toBe('https://identity.example.test/api/identity/users')
    expect(request.method).toBe('POST')
    await expect(request.clone().json()).resolves.toEqual({
      displayName: 'Player',
      email: 'player@example.test',
      password: 'a-secure-password',
    })
    expect(session).toMatchObject({
      id: 'session-id',
      kind: 'user',
      playerId: 'player-profile-id',
      token: {
        accessToken: 'access-token',
        refreshToken: 'refresh-token',
      },
    })
  })

  it('maps a guest player ID separately from its session ID', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        id: 'guest-session-id',
        kind: 'GUEST',
        accessToken: 'guest-access-token',
        expiresAt: '2026-11-30T12:00:00.000Z',
        refreshToken: 'guest-refresh-token',
        refreshExpiresAt: '2026-12-30T12:00:00.000Z',
        guest: { playerId: 'guest-player-id', nickname: 'Guest' },
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createAuthRepository(
      'https://identity.example.test/api/identity',
      fetcher,
    )

    const session = await repository.createGuestSession('Guest')

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected an Identity Request')
    expect(request.url).toBe('https://identity.example.test/api/identity/sessions/guest')
    await expect(request.clone().json()).resolves.toEqual({ nickname: 'Guest' })
    expect(session).toMatchObject({
      id: 'guest-session-id',
      kind: 'guest',
      playerId: 'guest-player-id',
      token: {
        accessToken: 'guest-access-token',
        refreshToken: 'guest-refresh-token',
      },
    })
  })

  it('pairs Kiosk devices using the contract pairing request', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        id: 'device-session-id',
        kind: 'DEVICE',
        accessToken: 'device-access-token',
        expiresAt: '2026-11-30T12:00:00.000Z',
        refreshToken: 'device-refresh-token',
        refreshExpiresAt: '2026-12-30T12:00:00.000Z',
        device: {
          id: 'device-id',
          venueId: 'venue-id',
          tableId: 'table-id',
          surface: 'KIOSK',
        },
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createAuthRepository(
      'https://identity.example.test/api/identity',
      fetcher,
    )

    await repository.pairDevice('A1B2C3')

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected an Identity Request')
    expect(request.url).toBe('https://identity.example.test/api/identity/devices/pair')
    await expect(request.clone().json()).resolves.toEqual({
      pairingCode: 'A1B2C3',
      surface: 'KIOSK',
    })
  })

  it('rejects a guest session without the contract player ID', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        id: 'guest-session-id',
        kind: 'GUEST',
        accessToken: 'guest-access-token',
        refreshToken: 'guest-refresh-token',
        expiresAt: '2026-11-30T12:00:00.000Z',
        refreshExpiresAt: '2026-12-30T12:00:00.000Z',
        guest: { nickname: 'Guest' },
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createAuthRepository(
      'https://identity.example.test/api/identity',
      fetcher,
    )

    await expect(repository.createGuestSession('Guest'))
      .rejects.toThrow('Player session response did not contain a player ID')
  })
})
