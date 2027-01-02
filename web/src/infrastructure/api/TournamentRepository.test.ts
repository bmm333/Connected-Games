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

  it('includes the backend problem detail in tournament errors', async () => {
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      vi.fn<typeof fetch>().mockResolvedValue(
        new Response(JSON.stringify({
          title: 'Conflict',
          status: 409,
          detail: 'The organization does not own this game type.',
        }), {
          status: 409,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
      ),
    )

    await expect(repository.createTournament({
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      minParticipants: 2,
      format: {
        type: 'SINGLE_ELIMINATION',
        seeding: 'RANDOM',
        thirdPlaceMatch: false,
      },
    })).rejects.toThrow(
      'Unable to create tournament (HTTP 409): The organization does not own this game type.',
    )
  })

  it('sends a supplied idempotency key when creating a tournament', async () => {
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify({ id: 'tournament-id' }), { status: 201 }),
    )
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await repository.createTournament({
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      minParticipants: 2,
      format: {
        type: 'SINGLE_ELIMINATION',
        seeding: 'RANDOM',
        thirdPlaceMatch: false,
      },
    }, 'stable-operation-key')

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected a Tournament API Request')
    expect(request.headers.get('Idempotency-Key')).toBe('stable-operation-key')
  })

  it('sends create and registration commands with idempotency keys', async () => {
    const tournament = {
      id: 'tournament-id',
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      status: 'DRAFT',
      format: { type: 'SINGLE_ELIMINATION', seeding: 'RANDOM', thirdPlaceMatch: false },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER',
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 0,
      createdAt: '2026-12-03T10:00:00.000Z',
    }
    const registration = {
      id: 'registration-id',
      tournamentId: 'tournament-id',
      participantId: 'player-id',
      displayName: 'Player',
      members: [{ playerId: 'player-id', displayName: 'Player' }],
      registeredAt: '2026-12-03T10:00:00.000Z',
    }
    const fetcher = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(JSON.stringify(tournament), { status: 201 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(registration), { status: 201 }))
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await expect(repository.createTournament({
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      minParticipants: 2,
      format: {
        type: 'SINGLE_ELIMINATION',
        seeding: 'RANDOM',
        thirdPlaceMatch: false,
      },
    })).resolves.toMatchObject({ id: 'tournament-id' })
    await repository.registerParticipant('tournament-id', {
      displayName: 'Player',
      members: [{ playerId: 'player-id', displayName: 'Player' }],
    })

    for (const [index, path] of [
      '/api/tournament/tournaments',
      '/api/tournament/tournaments/tournament-id/registrations',
    ].entries()) {
      const request = fetcher.mock.calls[index][0]
      expect(request).toBeInstanceOf(Request)
      if (!(request instanceof Request)) throw new Error('Expected a Tournament API Request')
      expect(request.url).toBe(`https://api.example.test${path}`)
      expect(request.headers.get('Idempotency-Key')).toMatch(
        /^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
      )
    }
  })

  it('sends Round Robin format and legs in a create request', async () => {
    const tournament = {
      id: 'round-robin-id',
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Campionato',
      status: 'DRAFT',
      format: { type: 'ROUND_ROBIN', legs: 2 },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER',
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 0,
      createdAt: '2026-12-03T10:00:00.000Z',
    }
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(JSON.stringify(tournament), { status: 201 }),
    )
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await repository.createTournament({
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Campionato',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 2 },
    })

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected a Tournament API Request')
    await expect(request.clone().json()).resolves.toMatchObject({
      format: { type: 'ROUND_ROBIN', legs: 2 },
    })
  })

  it('uses the contract methods and paths for tournament lifecycle and result commands', async () => {
    const tournament = {
      id: 'tournament-id',
      organizationId: 'organization-id',
      venueIds: ['venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      status: 'DRAFT',
      format: { type: 'SINGLE_ELIMINATION', seeding: 'RANDOM', thirdPlaceMatch: false },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER',
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 0,
      createdAt: '2026-12-03T10:00:00.000Z',
    }
    const match = {
      id: 'tournament-match-id',
      tournamentId: 'tournament-id',
      round: 1,
      slot: 0,
      status: 'COMPLETED',
      sides: [],
    }
    const fetcher = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(JSON.stringify(tournament), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(tournament), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(tournament), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(tournament), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(tournament), { status: 200 }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(match), { status: 200 }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await repository.updateTournament('tournament-id', { name: 'Updated Cup' })
    await repository.publishTournament('tournament-id')
    await repository.startTournament('tournament-id')
    await repository.cancelTournament('tournament-id')
    await repository.updateRegistrationSeed('tournament-id', 'registration-id', 3)
    await repository.withdrawRegistration('tournament-id', 'registration-id')
    await repository.setMatchResult('tournament-id', 'tournament-match-id', {
      redScore: 5,
      blueScore: 2,
      winnerSide: 'RED',
    })
    await repository.deleteTournament('tournament-id')

    const requests = fetcher.mock.calls.map(([input]) => input as Request)
    expect(requests.map((request) => [request.method, new URL(request.url).pathname]))
      .toEqual([
        ['PATCH', '/api/tournament/tournaments/tournament-id'],
        ['POST', '/api/tournament/tournaments/tournament-id/publish'],
        ['POST', '/api/tournament/tournaments/tournament-id/start'],
        ['POST', '/api/tournament/tournaments/tournament-id/cancel'],
        ['PATCH', '/api/tournament/tournaments/tournament-id/registrations/registration-id'],
        ['DELETE', '/api/tournament/tournaments/tournament-id/registrations/registration-id'],
        ['PUT', '/api/tournament/tournaments/tournament-id/matches/tournament-match-id/result'],
        ['DELETE', '/api/tournament/tournaments/tournament-id'],
      ])
  })

  it('sends the venues of a tournament when creating and updating it', async () => {
    const tournament = {
      id: 'tournament-id',
      organizationId: 'organization-id',
      venueIds: ['venue-id', 'second-venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      status: 'DRAFT',
      format: { type: 'ROUND_ROBIN', legs: 1 },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER',
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 0,
      createdAt: '2026-12-03T10:00:00.000Z',
    }
    const fetcher = vi.fn<typeof fetch>().mockImplementation(async () =>
      new Response(JSON.stringify(tournament), { status: 200 }),
    )
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await expect(repository.createTournament({
      organizationId: 'organization-id',
      venueIds: ['venue-id', 'second-venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })).resolves.toMatchObject({ venueIds: ['venue-id', 'second-venue-id'] })
    await repository.updateTournament('tournament-id', { venueIds: ['second-venue-id'] })
    await repository.updateTournament('tournament-id', { name: 'Coppa rinominata' })

    const requests = fetcher.mock.calls.map(([input]) => input as Request)
    expect(requests.map((request) => [request.method, new URL(request.url).pathname]))
      .toEqual([
        ['POST', '/api/tournament/tournaments'],
        ['PATCH', '/api/tournament/tournaments/tournament-id'],
        ['PATCH', '/api/tournament/tournaments/tournament-id'],
      ])
    await expect(requests[0].clone().json()).resolves.toEqual({
      organizationId: 'organization-id',
      venueIds: ['venue-id', 'second-venue-id'],
      gameTypeId: 'game-type-id',
      name: 'Coppa',
      minParticipants: 2,
      format: { type: 'ROUND_ROBIN', legs: 1 },
    })
    await expect(requests[1].clone().json()).resolves.toEqual({
      venueIds: ['second-venue-id'],
    })
    await expect(requests[2].clone().json()).resolves.toEqual({
      name: 'Coppa rinominata',
    })
  })

  it('asks for the ready matches on the tables of one venue', async () => {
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

    await expect(repository.listMatches('tournament-id', {
      status: 'READY',
      venueId: 'venue-id',
      limit: 500,
    })).resolves.toEqual([])

    const request = fetcher.mock.calls[0][0]
    expect(request).toBeInstanceOf(Request)
    if (!(request instanceof Request)) throw new Error('Expected a Tournament API Request')
    expect(request.method).toBe('GET')
    expect(request.url).toBe(
      'https://api.example.test/api/tournament/tournaments/tournament-id/matches?status=READY&venueId=venue-id&limit=500',
    )
  })

  it('puts a match on a table, frees it and reads the rejected results', async () => {
    const onTable = {
      id: 'tournament-match-id',
      tournamentId: 'tournament-id',
      round: 1,
      slot: 0,
      status: 'READY',
      sides: [],
      table: { venueId: 'venue-id', tableId: 'table-id' },
    }
    const { table: _table, ...freed } = onTable
    const rejected = [{
      matchId: 'match-id',
      tournamentMatchId: 'tournament-match-id',
      reason: 'OTHER_TABLE',
      venueId: 'venue-id',
      tableId: 'other-table-id',
      redScore: 5,
      blueScore: 3,
      endedAt: '2026-12-31T10:00:00.000Z',
      receivedAt: '2026-12-31T10:00:01.000Z',
    }]
    const fetcher = vi.fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(JSON.stringify(onTable), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(freed), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify(rejected), { status: 200 }))
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      fetcher,
    )

    await expect(repository.putMatchOnTable('tournament-id', 'tournament-match-id', {
      venueId: 'venue-id',
      tableId: 'table-id',
    })).resolves.toEqual(onTable)
    await expect(repository.freeMatchTable('tournament-id', 'tournament-match-id'))
      .resolves.toEqual(freed)
    await expect(repository.listRejectedResults('tournament-id', { limit: 50, offset: 10 }))
      .resolves.toEqual(rejected)

    const requests = fetcher.mock.calls.map(([input]) => input as Request)
    expect(requests.map((request) => [request.method, request.url]))
      .toEqual([
        ['PUT', 'https://api.example.test/api/tournament/tournaments/tournament-id/matches/tournament-match-id/table'],
        ['DELETE', 'https://api.example.test/api/tournament/tournaments/tournament-id/matches/tournament-match-id/table'],
        ['GET', 'https://api.example.test/api/tournament/tournaments/tournament-id/rejected-results?limit=50&offset=10'],
      ])
    await expect(requests[0].clone().json()).resolves.toEqual({
      venueId: 'venue-id',
      tableId: 'table-id',
    })
  })

  it('includes the backend problem detail when a match cannot go on a table', async () => {
    const repository = createTournamentRepository(
      'https://api.example.test/api/tournament',
      vi.fn<typeof fetch>().mockResolvedValue(
        new Response(JSON.stringify({
          title: 'Bad Request',
          status: 400,
          detail: 'The table is not a table of the venue.',
        }), {
          status: 400,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
      ),
    )

    await expect(repository.putMatchOnTable('tournament-id', 'tournament-match-id', {
      venueId: 'venue-id',
      tableId: 'table-id',
    })).rejects.toThrow(
      'Unable to put the tournament match on the table (HTTP 400): The table is not a table of the venue.',
    )
  })
})
