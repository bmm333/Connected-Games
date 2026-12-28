import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Session } from '@domain/auth/Session'

const store = vi.hoisted(() => new Map<string, unknown>())

vi.mock('@infrastructure/storage/PlatformKeyValueStore', () => ({
  createPlatformKeyValueStore: () => ({
    get: async (key: string) => store.get(key),
    set: async (key: string, value: unknown) => void store.set(key, value),
    remove: async (key: string) => void store.delete(key),
  }),
}))
vi.mock('@shared/communication/config', async (original) => {
  const config = await original<typeof import('@shared/communication/config')>()
  return {
    ...config,
    identityBaseUrl: 'https://api.example.test/api/identity',
    communicationConfig: { ...config.communicationConfig, useMocks: false, apiBaseUrl: 'https://api.example.test' },
  }
})

const SESSION_KEY = 'PARTITA_AUTH_SESSION_V1'

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } })
}

afterEach(() => vi.unstubAllGlobals())

describe('player dependencies', () => {
  // As Identity does: a refresh token works once, and the session ends when it is sent again.
  it('renews the session once when the profile and the catalog need it together', async () => {
    store.set(SESSION_KEY, {
      id: 'session-id',
      kind: 'user',
      playerId: 'player-id',
      token: { accessToken: 'expired', refreshToken: 'refresh-1' },
      surface: 'player',
      createdAt: new Date().toISOString(),
    } satisfies Session)
    const refreshes: string[] = []
    vi.stubGlobal('fetch', vi.fn<typeof fetch>(async (input, init) => {
      const request = input instanceof Request ? input : new Request(input, init)
      if (request.url.endsWith('/sessions/refresh')) {
        const { refreshToken } = await request.json() as { refreshToken: string }
        refreshes.push(refreshToken)
        if (refreshes.length > 1) return json({ title: 'Unauthorized' }, 401)
        return json({
          id: 'session-id',
          kind: 'USER',
          accessToken: 'renewed',
          refreshToken: 'refresh-2',
          user: { playerId: 'player-id', displayName: 'Ada' },
        })
      }
      const authorization = new Headers(init?.headers ?? request.headers).get('Authorization')
      if (authorization !== 'Bearer renewed') return json({ title: 'Unauthorized' }, 401)
      return request.url.endsWith('/users/me')
        ? json({ id: 'user-id', displayName: 'Ada', email: 'ada@example.test', playerId: 'player-id' })
        : json([])
    }))
    const { createPlayerDependencies } = await import('./composition-root')
    const { auth, catalog } = createPlayerDependencies()

    await Promise.all([auth.getCurrentUser(), catalog.listVenues()])

    expect(refreshes).toEqual(['refresh-1'])
    expect(store.get(SESSION_KEY)).toMatchObject({ token: { accessToken: 'renewed', refreshToken: 'refresh-2' } })
  })
})
