import createClient from 'openapi-fetch'
import { SeatHttpError, type SeatClient, type SeatRequest } from '@domain/simulator'
import type { components, paths } from '@shared/api/generated/match'

function mapRequest(
  { data, response }: { data?: components['schemas']['SeatRequest']; response: Response },
): SeatRequest {
  if (!response.ok) throw new SeatHttpError(response.status)
  if (!data?.id || !['PENDING', 'ACCEPTED', 'REFUSED'].includes(data.status)) {
    throw new Error('Invalid seat request')
  }
  return { id: data.id, status: data.status, ...(data.reason ? { reason: data.reason } : {}) }
}

/** `fetcher` must not send a request again on its own: a seat taken twice is refused the second time. */
export function createSeatRestClient(baseUrl: string, fetcher: typeof fetch): SeatClient {
  const client = createClient<paths>({ baseUrl, fetch: fetcher })
  return {
    async takeSeat({ tableId, ...body }) {
      return mapRequest(await client.POST('/tables/{tableId}/seats', { params: { path: { tableId } }, body }))
    },
    async leaveSeat(tableId, venueId) {
      return mapRequest(await client.DELETE('/tables/{tableId}/seats/mine', {
        params: { path: { tableId }, query: { venueId } },
      }))
    },
    async getSeatRequest(requestId) {
      return mapRequest(await client.GET('/seat-requests/{requestId}', { params: { path: { requestId } } }))
    },
  }
}
