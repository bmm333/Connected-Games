import { describe, expect, it, vi } from 'vitest'
import { createSeatRestClient } from './SeatRestClient'

const TABLE = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const VENUE = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f11'
const REQUEST = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f12'

function clientWith(status: number, body?: unknown) {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async () =>
    new Response(body === undefined ? null : JSON.stringify(body), { status }))
  return { fetcher, client: createSeatRestClient('https://api.example.test/api/match', fetcher) }
}

const answer = { id: REQUEST, tableId: TABLE, kind: 'JOIN', side: 'RED', status: 'PENDING' }

describe('SeatRestClient', () => {
  it('asks for a seat with the body of the contract', async () => {
    const { client, fetcher } = clientWith(202, answer)

    await expect(client.takeSeat({
      tableId: TABLE, venueId: VENUE, side: 'RED', joinCode: 'abc', displayName: 'Ada',
    })).resolves.toEqual({ id: REQUEST, status: 'PENDING' })

    const request = fetcher.mock.calls[0]![0] as Request
    expect(request.method).toBe('POST')
    expect(request.url).toBe(`https://api.example.test/api/match/tables/${TABLE}/seats`)
    await expect(request.json()).resolves.toEqual({
      venueId: VENUE, side: 'RED', joinCode: 'abc', displayName: 'Ada',
    })
  })

  it('leaves a seat and follows a request', async () => {
    const { client, fetcher } = clientWith(200, { ...answer, status: 'REFUSED', reason: 'BAD_CODE' })

    await client.leaveSeat(TABLE, VENUE)
    await expect(client.getSeatRequest(REQUEST)).resolves
      .toEqual({ id: REQUEST, status: 'REFUSED', reason: 'BAD_CODE' })

    expect(fetcher.mock.calls.map(([input]) => `${(input as Request).method} ${(input as Request).url}`)).toEqual([
      `DELETE https://api.example.test/api/match/tables/${TABLE}/seats/mine?venueId=${VENUE}`,
      `GET https://api.example.test/api/match/seat-requests/${REQUEST}`,
    ])
  })

  it.each([401, 403, 429, 503])('tells HTTP %i, also without a body, and does not ask again', async (status) => {
    const { client, fetcher } = clientWith(status)

    await expect(client.leaveSeat(TABLE, VENUE)).rejects.toMatchObject({ name: 'SeatHttpError', status })
    expect(fetcher).toHaveBeenCalledOnce()
  })

  it('rejects an answer that is not a seat request', async () => {
    await expect(clientWith(200, { id: REQUEST, status: 'MAYBE' }).client.getSeatRequest(REQUEST))
      .rejects.toThrow('Invalid seat request')
  })
})
