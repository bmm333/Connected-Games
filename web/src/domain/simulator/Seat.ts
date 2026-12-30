import type { MatchSide } from './MatchEvent'

export type SeatRefusal =
  | 'BAD_CODE'
  | 'SIDE_TAKEN'
  | 'ALREADY_SEATED'
  | 'NOT_SEATED'
  | 'UNKNOWN_TABLE'
  | 'NO_ANSWER'

/** What the hub did with a request to take or leave a seat (ADR026). */
export interface SeatRequest {
  readonly id: string
  readonly status: 'PENDING' | 'ACCEPTED' | 'REFUSED'
  readonly reason?: SeatRefusal
}

export interface TakeSeat {
  readonly tableId: string
  readonly venueId: string
  readonly side: MatchSide
  readonly joinCode: string
  readonly displayName: string
}

/** The seats of the next match of a table. The player is always the one of the session. */
export interface SeatClient {
  takeSeat(seat: TakeSeat): Promise<SeatRequest>
  leaveSeat(tableId: string, venueId: string): Promise<SeatRequest>
  getSeatRequest(requestId: string): Promise<SeatRequest>
}

export class SeatHttpError extends Error {
  readonly status: number

  constructor(status: number) {
    super(`Seat request failed (HTTP ${status})`)
    this.name = 'SeatHttpError'
    this.status = status
  }
}
