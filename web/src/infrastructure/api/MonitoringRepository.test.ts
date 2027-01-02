import { describe, expect, it, vi } from 'vitest'
import { createMonitoringRepository } from './MonitoringRepository'

const BASE_URL = 'https://api.example.test/api/match'

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': status < 400 ? 'application/json' : 'application/problem+json' },
  })
}

function requestOf(fetcher: ReturnType<typeof vi.fn<typeof fetch>>, index = 0): Request {
  const request = fetcher.mock.calls[index][0]
  if (!(request instanceof Request)) throw new Error('Expected a Match API Request')
  return request
}

describe('createMonitoringRepository', () => {
  it('reads the hub of a venue under the Match contract prefix', async () => {
    const hub = {
      venueId: 'venue-id',
      online: true,
      since: '2027-01-02T12:00:00Z',
      lastStatusAt: '2027-01-02T14:59:00Z',
      version: '1.4.0',
      tables: ['table-id'],
      pendingEvents: 3,
      localBroker: true,
    }
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(json(hub))
    const repository = createMonitoringRepository(BASE_URL, fetcher)

    await expect(repository.getVenueHub('venue-id')).resolves.toEqual(hub)
    expect(requestOf(fetcher).url).toBe('https://api.example.test/api/match/venues/venue-id/hub')
    expect(requestOf(fetcher).method).toBe('GET')
  })

  it('maps a hub that never connected to no state', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(json({ title: 'Not Found', status: 404 }, 404))
    const repository = createMonitoringRepository(BASE_URL, fetcher)

    await expect(repository.getVenueHub('venue-id')).resolves.toBeUndefined()
    expect(fetcher).toHaveBeenCalledOnce()
  })

  it('reads the activity of the tables of a venue', async () => {
    const activity = [
      { tableId: 'table-1', lastEventAt: '2027-01-02T14:58:00Z', currentMatchId: 'match-1' },
      { tableId: 'table-2', lastEventAt: '2027-01-02T10:00:00Z' },
    ]
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(json(activity))
    const repository = createMonitoringRepository(BASE_URL, fetcher)

    await expect(repository.listTablesActivity('venue-id')).resolves.toEqual(activity)
    expect(requestOf(fetcher).url).toBe(
      'https://api.example.test/api/match/venues/venue-id/tables/activity',
    )
  })

  it('lists every hub of the platform', async () => {
    const hubs = [
      { venueId: 'venue-2', online: false, since: '2027-01-02T14:00:00Z' },
      { venueId: 'venue-1', online: true, since: '2027-01-01T09:00:00Z' },
    ]
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(json(hubs))
    const repository = createMonitoringRepository(BASE_URL, fetcher)

    await expect(repository.listHubs()).resolves.toEqual(hubs)
    expect(requestOf(fetcher).url).toBe('https://api.example.test/api/match/hubs')
  })

  it('surfaces a refusal with the problem detail instead of an empty state', async () => {
    const repository = createMonitoringRepository(
      BASE_URL,
      vi.fn<typeof fetch>().mockImplementation(async () => json({
        title: 'Forbidden',
        status: 403,
        detail: 'The user does not manage this venue.',
      }, 403)),
    )

    await expect(repository.getVenueHub('venue-id')).rejects.toThrow(
      'Unable to load the hub of the venue (HTTP 403): The user does not manage this venue.',
    )
    await expect(repository.listTablesActivity('venue-id')).rejects.toThrow(
      'Unable to load the activity of the tables (HTTP 403)',
    )
  })

  it('fails on an error answer without a body', async () => {
    const repository = createMonitoringRepository(
      BASE_URL,
      vi.fn<typeof fetch>().mockResolvedValue(
        new Response(null, { status: 401, headers: { 'Content-Length': '0' } }),
      ),
    )

    await expect(repository.listHubs()).rejects.toThrow('Unable to load the hubs (HTTP 401)')
  })
})
