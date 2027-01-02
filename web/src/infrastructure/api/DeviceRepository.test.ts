import { describe, expect, it, vi } from 'vitest'
import { createAuthenticatedFetch } from './AuthenticatedFetch'
import { createDeviceRepository } from './DeviceRepository'

const BASE_URL = 'https://identity.example.test/api/identity'

function requestOf(fetcher: ReturnType<typeof vi.fn<typeof fetch>>, index = 0): Request {
  const request = fetcher.mock.calls[index][0]
  if (!(request instanceof Request)) throw new Error('Expected an Identity Request')
  return request
}

describe('createDeviceRepository', () => {
  it('lists the paired screens of a venue with the session of the manager', async () => {
    const screens = [{
      id: 'device-id',
      venueId: 'venue-id',
      tableId: 'table-id',
      surface: 'KIOSK',
      pairedAt: '2026-12-20T18:00:00Z',
      lastSeenAt: '2027-01-02T14:45:00Z',
    }]
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify(screens), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const authenticatedFetch = createAuthenticatedFetch({
      getSession: vi.fn().mockResolvedValue({
        user: { id: 'manager-id' },
        role: 'venue_manager',
        permissions: [],
        token: { accessToken: 'manager-access-token' },
        expiresAt: '2027-01-03T10:00:00.000Z',
      }),
      onUnauthorized: vi.fn(),
      fetcher,
    })
    const repository = createDeviceRepository(BASE_URL, authenticatedFetch)

    await expect(repository.listVenueDevices('venue-id')).resolves.toEqual(screens)
    const [input, init] = fetcher.mock.calls[0]
    const headers = new Headers(input instanceof Request ? input.headers : undefined)
    new Headers(init?.headers).forEach((value, key) => headers.set(key, value))
    expect(headers.get('Authorization')).toBe('Bearer manager-access-token')
    expect(requestOf(fetcher).url).toBe(
      'https://identity.example.test/api/identity/venues/venue-id/devices',
    )
  })

  it('unpairs a screen with a DELETE', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 204 }))
    const repository = createDeviceRepository(BASE_URL, fetcher)

    await expect(repository.unpairDevice('device-id')).resolves.toBeUndefined()
    expect(requestOf(fetcher).url).toBe('https://identity.example.test/api/identity/devices/device-id')
    expect(requestOf(fetcher).method).toBe('DELETE')
  })

  it('treats a screen that is already gone as unpaired', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ title: 'Not Found', status: 404 }), {
        status: 404,
        headers: { 'Content-Type': 'application/problem+json' },
      }),
    )
    const repository = createDeviceRepository(BASE_URL, fetcher)

    await expect(repository.unpairDevice('device-id')).resolves.toBeUndefined()
  })

  it('surfaces a refusal with the problem detail', async () => {
    const repository = createDeviceRepository(
      BASE_URL,
      vi.fn<typeof fetch>().mockImplementation(async () => new Response(JSON.stringify({
        title: 'Forbidden',
        status: 403,
        detail: 'The user does not manage the venue of the screen.',
      }), {
        status: 403,
        headers: { 'Content-Type': 'application/problem+json' },
      })),
    )

    await expect(repository.unpairDevice('device-id')).rejects.toThrow(
      'Unable to unpair the screen (HTTP 403): The user does not manage the venue of the screen.',
    )
    await expect(repository.listVenueDevices('venue-id')).rejects.toThrow(
      'Unable to load the screens of the venue (HTTP 403)',
    )
  })
})
