import type { MatchSide, MatchStarted } from './MatchEvent'

// What the console asks the hub on the venue broker (contracts/schemas/table-command.schema.json)
export type TableCommand =
  | TableCommandEnvelope & { readonly type: 'StartMatch'; readonly payload: MatchStarted }
  | TableCommandEnvelope & { readonly type: 'ScoreGoal'; readonly payload: { readonly side: MatchSide } }
  | TableCommandEnvelope & {
    readonly type: 'EndMatch'
    readonly payload: { readonly reason: 'TIME_EXPIRED' | 'CANCELLED' }
  }
  | TableCommandEnvelope & { readonly type: 'ClearSeats'; readonly payload: Readonly<Record<string, never>> }

interface TableCommandEnvelope {
  // Chosen by the sender and kept on every retry: the hub applies a command once
  readonly commandId: string
  readonly source: 'CAMERA' | 'IR' | 'BUTTON' | 'EMULATED'
}

export interface TableCommandPublisher {
  connect(): Promise<void>
  send(venueId: string, tableId: string, command: TableCommand): Promise<void>
}
