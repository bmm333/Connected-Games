import { describe, expect, it, vi } from 'vitest'
import { createAuthenticatedFetch } from '../AuthenticatedFetch'
import { createIdentityDeviceRepository } from './IdentityDeviceRepository'

describe('IdentityDeviceRepository', () => {
  it('creates pairing codes through the authenticated Identity contract', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        code: 'A1B2C3',
        expiresAt: '2026-11-30T12:00:00.000Z',
      }), {
        status: 201,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        user: { id: 'manager-id' },
        role: 'venue_manager',
        permissions: [],
        token: { accessToken: 'manager-access-token' },
        expiresAt: '2026-12-01T10:00:00.000Z',
      }),
      onUnauthorized: vi.fn(),
      fetcher,
    })
    const repository = createIdentityDeviceRepository(
      authenticatedFetch,
      'https://identity.example.test/api/identity',
    )

    await expect(repository.createPairingCode('venue-id', 'table-id'))
      .resolves.toEqual({
        code: 'A1B2C3',
        expiresAt: '2026-11-30T12:00:00.000Z',
      })

    const [input, init] = fetcher.mock.calls[0]
    const headers = new Headers(input instanceof Request ? input.headers : undefined)
    new Headers(init?.headers).forEach((value, key) => headers.set(key, value))
    expect(headers.get('Authorization')).toBe('Bearer manager-access-token')
    expect(input).toBeInstanceOf(Request)
    if (!(input instanceof Request)) throw new Error('Expected an Identity Request')
    expect(input.url).toBe(
      'https://identity.example.test/api/identity/devices/pairing-codes',
    )
    await expect(input.clone().json()).resolves.toEqual({
      venueId: 'venue-id',
      tableId: 'table-id',
      surface: 'KIOSK',
    })
  })
})
