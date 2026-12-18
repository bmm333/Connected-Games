import { afterEach, describe, expect, it, vi } from 'vitest'
import { createHttpConsoleAuthApiClient } from './HttpConsoleAuthApiClient'

const user = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f22',
  email: 'admin@example.test',
  displayName: 'Admin',
  roles: [{ role: 'PLATFORM_ADMIN' }],
}

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } })
}

afterEach(() => vi.unstubAllGlobals())

// ADR013: from the hub the console calls the gateway cross-origin. A request with credentials needs
// Access-Control-Allow-Credentials, which the gateway does not send, and identity sets no cookies:
// the browser would drop the answer and the console could not log in.
describe('console identity client', () => {
  it('sends no credentials on any call', async () => {
    const fetchFn = vi.fn<typeof fetch>((request) => Promise.resolve(
      (request as Request).url.endsWith('/sessions/current') ? new Response(null, { status: 204 }) : json(user, 201),
    ))
    vi.stubGlobal('fetch', fetchFn)
    const client = createHttpConsoleAuthApiClient('https://api.example.test/api/identity')

    await client.login({ email: user.email, password: 'secret' })
    await client.refreshToken('refresh')
    await client.getCurrentUser('access', fetchFn)
    await client.logout('access', fetchFn)

    expect(fetchFn).toHaveBeenCalledTimes(4)
    for (const [request] of fetchFn.mock.calls) {
      expect((request as Request).url).toMatch(/^https:\/\/api\.example\.test\/api\/identity\//)
      expect((request as Request).credentials).not.toBe('include')
    }
  })
})
