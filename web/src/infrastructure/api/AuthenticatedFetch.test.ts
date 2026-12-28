import { describe, expect, it, vi } from 'vitest'
import {
  AuthenticationRefreshError,
  TokenRefreshHttpError,
  createAuthenticatedFetch,
} from './AuthenticatedFetch'

describe('AuthenticatedFetch', () => {
  it('attaches a bearer token and refreshes once after an unauthorized response', async () => {
    const session = {
      id: 'session',
      token: { accessToken: 'expired', refreshToken: 'refresh' },
    }
    const getSession = vi.fn().mockResolvedValue(session)
    const refreshToken = vi.fn().mockResolvedValue({
      accessToken: 'renewed',
      refreshToken: 'rotated',
    })
    const saveSession = vi.fn()
    const fetcher = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response('', { status: 401 }))
      .mockResolvedValueOnce(new Response('ok', { status: 200 }))
    const authenticatedFetch = createAuthenticatedFetch({
      getSession,
      refreshToken,
      saveSession,
      onUnauthorized: vi.fn(),
      fetcher,
    })

    await authenticatedFetch('/api/stats/leaderboard')

    expect(new Headers(fetcher.mock.calls[0][1]?.headers).get('Authorization'))
      .toBe('Bearer expired')
    expect(new Headers(fetcher.mock.calls[1][1]?.headers).get('Authorization'))
      .toBe('Bearer renewed')
    expect(saveSession).toHaveBeenCalledWith({
      ...session,
      token: { accessToken: 'renewed', refreshToken: 'rotated' },
    })
  })

  it('shares a refresh request between concurrent unauthorized calls', async () => {
    const session = {
      id: 'session',
      token: { accessToken: 'expired', refreshToken: 'refresh' },
    }
    const fetcher = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response('', { status: 401 }))
      .mockResolvedValueOnce(new Response('', { status: 401 }))
      .mockResolvedValueOnce(new Response('ok', { status: 200 }))
      .mockResolvedValueOnce(new Response('ok', { status: 200 }))
    const refreshToken = vi.fn().mockResolvedValue({
      accessToken: 'renewed',
      refreshToken: 'rotated',
    })
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue(session),
      refreshToken,
      saveSession: vi.fn(),
      onUnauthorized: vi.fn(),
      fetcher,
    })

    await Promise.all([
      authenticatedFetch('/api/catalog/venues'),
      authenticatedFetch('/api/catalog/game-types'),
    ])

    expect(refreshToken).toHaveBeenCalledOnce()
    expect(fetcher).toHaveBeenCalledTimes(4)
    expect(new Headers(fetcher.mock.calls[2][1]?.headers).get('Authorization'))
      .toBe('Bearer renewed')
    expect(new Headers(fetcher.mock.calls[3][1]?.headers).get('Authorization'))
      .toBe('Bearer renewed')
  })

  it('reuses a rotated token for a late 401 from the same expired access token', async () => {
    let releaseDelayedResponse: (() => void) | undefined
    const delayedResponse = new Promise<void>((resolve) => {
      releaseDelayedResponse = resolve
    })
    const fetcher = vi.fn<typeof fetch>(async (input, init) => {
      const requestUrl = input instanceof Request ? input.url : String(input)
      const headers = new Headers(input instanceof Request ? input.headers : undefined)
      new Headers(init?.headers).forEach((value, key) => headers.set(key, value))
      if (requestUrl.endsWith('/delayed') && headers.get('Authorization') === 'Bearer expired') {
        await delayedResponse
      }
      return new Response('', {
        status: headers.get('Authorization') === 'Bearer expired' ? 401 : 200,
      })
    })
    const refreshToken = vi.fn().mockResolvedValue({
      accessToken: 'renewed',
      refreshToken: 'rotated',
    })
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        id: 'session',
        token: { accessToken: 'expired', refreshToken: 'refresh' },
      }),
      refreshToken,
      saveSession: vi.fn(),
      onUnauthorized: vi.fn(),
      fetcher,
    })
    const delayedRequest = authenticatedFetch('/api/delayed')

    await authenticatedFetch('/api/immediate')
    releaseDelayedResponse?.()
    await delayedRequest

    expect(refreshToken).toHaveBeenCalledOnce()
  })

  it('surfaces refresh failure as an authentication error and clears the session', async () => {
    const onUnauthorized = vi.fn()
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        id: 'session',
        token: { accessToken: 'expired', refreshToken: 'refresh' },
      }),
      refreshToken: vi.fn().mockRejectedValue(new TokenRefreshHttpError(401)),
      saveSession: vi.fn(),
      onUnauthorized,
      fetcher: vi.fn<typeof fetch>().mockResolvedValue(
        new Response('', { status: 401 }),
      ),
    })

    await expect(authenticatedFetch('/api/stats/leaderboard'))
      .rejects.toBeInstanceOf(AuthenticationRefreshError)
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })

  it.each([
    ['the gateway answers 429', new TokenRefreshHttpError(429)],
    ['Identity is down', new TokenRefreshHttpError(503)],
    ['there is no network', new TypeError('Failed to fetch')],
  ])('keeps the session when %s, and renews it at the next request', async (_case, failure) => {
    const onUnauthorized = vi.fn()
    const refreshToken = vi.fn()
      .mockRejectedValueOnce(failure)
      .mockResolvedValueOnce({ accessToken: 'renewed', refreshToken: 'rotated' })
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        id: 'session',
        token: { accessToken: 'expired', refreshToken: 'refresh' },
      }),
      refreshToken,
      saveSession: vi.fn(),
      onUnauthorized,
      fetcher: vi.fn<typeof fetch>(async (_input, init) => new Response('', {
        status: new Headers(init?.headers).get('Authorization') === 'Bearer renewed' ? 200 : 401,
      })),
    })

    await expect(authenticatedFetch('/api/catalog/venues')).rejects.toBe(failure)
    await expect(authenticatedFetch('/api/catalog/venues')).resolves.toHaveProperty('status', 200)
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('does not clear the session when a request returns 403', async () => {
    const onUnauthorized = vi.fn()
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        id: 'session',
        token: { accessToken: 'valid', refreshToken: 'refresh' },
      }),
      onUnauthorized,
      fetcher: vi.fn<typeof fetch>().mockResolvedValue(
        new Response('', { status: 403 }),
      ),
    })

    const response = await authenticatedFetch('/api/tournaments')

    expect(response.status).toBe(403)
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('does not clear the session when a refreshed request returns 403', async () => {
    const onUnauthorized = vi.fn()
    const fetcher = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response('', { status: 401 }))
      .mockResolvedValueOnce(new Response('', { status: 403 }))
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        id: 'session',
        token: { accessToken: 'expired', refreshToken: 'refresh' },
      }),
      refreshToken: vi.fn().mockResolvedValue({ accessToken: 'renewed' }),
      saveSession: vi.fn(),
      onUnauthorized,
      fetcher,
    })

    const response = await authenticatedFetch('/api/tournaments')

    expect(response.status).toBe(403)
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('preserves headers and request bodies from OpenAPI Request objects across refresh', async () => {
    const sentHeaders: Headers[] = []
    const fetcher = vi.fn<typeof fetch>(async (input, init) => {
      const headers = new Headers(input instanceof Request ? input.headers : undefined)
      new Headers(init?.headers).forEach((value, key) => headers.set(key, value))
      sentHeaders.push(headers)
      return new Response('', {
        status: sentHeaders.length === 1 ? 401 : 200,
      })
    })
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        id: 'session',
        token: { accessToken: 'expired', refreshToken: 'refresh' },
      }),
      refreshToken: vi.fn().mockResolvedValue({ accessToken: 'renewed' }),
      saveSession: vi.fn(),
      onUnauthorized: vi.fn(),
      fetcher,
    })
    const request = new Request('https://api.example.test/users', {
      method: 'POST',
      headers: {
        Accept: 'application/json',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ displayName: 'Player' }),
    })

    await authenticatedFetch(request)

    expect(sentHeaders.map((headers) => headers.get('Accept')))
      .toEqual(['application/json', 'application/json'])
    expect(sentHeaders.map((headers) => headers.get('Authorization')))
      .toEqual(['Bearer expired', 'Bearer renewed'])
    const retryRequest = fetcher.mock.calls[1][0]
    expect(retryRequest).toBeInstanceOf(Request)
    if (!(retryRequest instanceof Request)) throw new Error('Expected a retry Request')
    await expect(retryRequest.clone().json()).resolves.toEqual({
      displayName: 'Player',
    })
  })
})
