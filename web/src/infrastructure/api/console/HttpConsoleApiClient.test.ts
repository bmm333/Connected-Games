import { describe, expect, it, vi } from 'vitest'
import { createAuthenticatedFetch } from '../AuthenticatedFetch'
import { createHttpConsoleApiClient } from './HttpConsoleApiClient'

describe('HttpConsoleApiClient', () => {
  it('sends the stored bearer token on Console API requests', async () => {
    const session = {
      user: { id: 'user-id' },
      role: 'venue_manager',
      permissions: [],
      token: { accessToken: 'console-access-token' },
      expiresAt: '2026-12-01T10:00:00.000Z',
    }
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response('{}', {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue(session),
      onUnauthorized: vi.fn(),
      fetcher,
    })
    const client = createHttpConsoleApiClient(
      '/api/console',
      authenticatedFetch,
    )

    await client.getOverview()

    expect(new Headers(fetcher.mock.calls[0][1]?.headers).get('Authorization'))
      .toBe('Bearer console-access-token')
  })
})
