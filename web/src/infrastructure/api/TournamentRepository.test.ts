import { describe, expect, it, vi } from 'vitest'
import { createTournamentRepository } from './TournamentRepository'

describe('createTournamentRepository', () => {
  it('uses the Tournament contract prefix and serializes list filters', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response('[]', {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await expect(repository.listTournaments({
      status: 'REGISTRATION_OPEN',
      venueId: 'venue-id',
      limit: 10,
    })).resolves.toEqual([])

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected a Tournament API Request')
    expect(request.url).toBe(
      'https://api.example.test/api/tournament/tournaments?status=REGISTRATION_OPEN&venueId=venue-id&limit=10',
    )
    expect(request.method).toBe('GET')
  })

  it('maps a missing tournament to an empty detail result', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({
        title: 'Not Found',
        status: 404,
      }), {
        status: 404,
        headers: { 'Content-Type': 'application/problem+json' },
      }),
    )
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await expect(repository.getTournament('tournament-id')).resolves.toBeUndefined()
    expect(fetcher).toHaveBeenCalledOnce()
  })

  it('loads one tournament bracket match by both contract IDs', async () => {
    const bracketMatch = {
      id: 'match-id',
      tournamentId: 'tournament-id',
      round: 1,
      slot: 0,
      status: 'READY',
      sides: [],
    }
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify(bracketMatch), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await expect(repository.getMatch('tournament-id', 'match-id'))
      .resolves.toEqual(bracketMatch)
    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected a Tournament API Request')
    expect(request.url).toBe(
      'https://api.example.test/api/tournament/tournaments/tournament-id/matches/match-id',
    )
  })

  it('surfaces authorization failures instead of returning empty tournament data', async () => {
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 401 })),
    )

    await expect(repository.listTournaments()).rejects.toThrow(
      'Unable to load tournaments (HTTP 401)',
    )
  })
})
