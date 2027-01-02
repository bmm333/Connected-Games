import { describe, expect, it, vi } from 'vitest'
import { createCommunicationServices } from './createCommunicationServices'

describe('createCommunicationServices', () => {
  it('uses authenticated and public fetch adapters according to Catalog security', async () => {
    const authenticatedFetch = vi.fn<typeof fetch>().mockImplementation(async () =>
      new Response('[]', {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const publicFetch = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        table: {
          id: 'table-id',
          venueId: 'venue-id',
          name: 'Table',
          code: 'DEMO01',
          gameTypeId: 'game-type-id',
          status: 'FREE',
        },
        venue: { id: 'venue-id', name: 'Venue', city: 'Rome', type: 'PUBLIC' },
        gameType: {
          id: 'game-type-id',
          name: 'Foosball',
          mode: 'INDIVIDUAL',
          participantsPerSide: 1,
          pointsToWin: 5,
        },
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const communication = createCommunicationServices(
      { useMocks: false, apiBaseUrl: 'https://api.example.test' },
      authenticatedFetch,
      publicFetch,
    )

    await expect(communication.catalog.listVenues()).resolves.toEqual([])
    await expect(communication.tournaments.listTournaments()).resolves.toEqual([])
    await communication.catalog.resolveTableByCode('DEMO01')
    expect(authenticatedFetch).toHaveBeenCalledTimes(2)
    const tournamentRequest = authenticatedFetch.mock.calls[1][0]
    expect(tournamentRequest).toBeInstanceOf(Request)
    if (!(tournamentRequest instanceof Request)) {
      throw new Error('Expected an authenticated Tournament request')
    }
    expect(tournamentRequest.url).toBe('https://api.example.test/api/tournament/tournaments')
    expect(publicFetch).toHaveBeenCalledOnce()
  })

  it('reads the monitoring from Match and the screens from Identity with the authenticated fetch', async () => {
    vi.stubEnv('VITE_IDENTITY_API_URL', '')
    const authenticatedFetch = vi.fn<typeof fetch>().mockImplementation(async () =>
      new Response('[]', {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const communication = createCommunicationServices(
      { useMocks: false, apiBaseUrl: 'https://api.example.test' },
      authenticatedFetch,
      vi.fn<typeof fetch>(),
    )

    await expect(communication.monitoring.listHubs()).resolves.toEqual([])
    await expect(communication.devices.listVenueDevices('venue-id')).resolves.toEqual([])

    const urls = authenticatedFetch.mock.calls.map(([input]) =>
      input instanceof Request ? input.url : String(input))
    expect(urls).toEqual([
      'https://api.example.test/api/match/hubs',
      'https://api.example.test/api/identity/venues/venue-id/devices',
    ])
    vi.unstubAllEnvs()
  })
})
