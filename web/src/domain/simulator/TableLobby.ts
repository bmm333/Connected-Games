import type { MatchSide } from './MatchEvent'

/** The code of the QR and the seats of the next match of a table (contracts/schemas/table-lobby.schema.json). */
export interface TableLobby {
  readonly joinCode: string
  readonly seats: readonly {
    readonly side: MatchSide
    readonly participantId: string
    readonly displayName: string
  }[]
}

export interface TableLobbyState {
  /** False also when the venue broker cannot be reached: nobody would answer who scans the QR code. */
  readonly hubOnline: boolean
  /** Missing until the hub says it, and with a hub older than ADR026. */
  readonly lobby?: TableLobby
}

export interface TableLobbyClient {
  subscribe(tableId: string, onState: (state: TableLobbyState) => void): () => void
}
