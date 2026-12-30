import type { SimulatorCatalogRepository } from '../catalog/CatalogRepository'
import type { StatsRepository } from '../stats/StatsRepository'
import type { TournamentRepository } from '../tournament/TournamentRepository'
import type { Match, MatchEventPublisher, MatchTimelineEntry } from './MatchEvent'
import type { SeatClient } from './Seat'
import type { TableLobbyClient } from './TableLobby'

export type MatchStreamStatus = 'connecting' | 'connected' | 'disconnected' | 'retrying' | 'error'

export interface MatchRestClient {
  getCurrentMatch(tableId: string): Promise<Match | undefined>
  getMatch(matchId: string): Promise<Match | undefined>
  getMatchTimeline(matchId: string): Promise<readonly MatchTimelineEntry[] | undefined>
}

export interface MatchSseClient {
  subscribe(
    tableId: string,
    onMatch: (match: Match) => void,
    onStatus: (status: MatchStreamStatus) => void,
  ): () => void
}

export interface MatchMqttClient {
  subscribe(
    match: Match,
    onMatch: (match: Match) => void,
    onStatus: (status: MatchStreamStatus) => void,
  ): () => void
}

export interface CommunicationServices {
  readonly catalog: SimulatorCatalogRepository
  readonly matches: MatchRestClient & MatchSseClient
  readonly seats: SeatClient
  /** Only in the mock: the real one needs the venue broker, which each surface connects to. */
  readonly lobbies?: TableLobbyClient
  readonly matchDisplay: MatchMqttClient
  readonly matchEvents: MatchEventPublisher
  readonly stats: StatsRepository
  readonly tournaments: TournamentRepository
}

