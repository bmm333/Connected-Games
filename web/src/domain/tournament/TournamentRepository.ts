export type TournamentStatus =
  | 'DRAFT'
  | 'REGISTRATION_OPEN'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'CANCELLED'

export type TournamentMatchStatus = 'PENDING' | 'READY' | 'COMPLETED'
export type TournamentSide = 'RED' | 'BLUE'
export type TournamentTiebreaker =
  | 'WINS'
  | 'SCORE_DIFFERENCE'
  | 'SCORE_FOR'
  | 'HEAD_TO_HEAD'
  | 'BUCHHOLZ'

export type TournamentFormat =
  | {
    readonly type: 'SINGLE_ELIMINATION'
    readonly seeding: 'MANUAL' | 'RANDOM'
    readonly thirdPlaceMatch: boolean
  }
  | { readonly type: 'ROUND_ROBIN'; readonly legs: number }

export type TournamentSupportedFormat = TournamentFormat

export type TournamentRejectionReason =
  | 'NOT_ON_A_TABLE'
  | 'OTHER_TABLE'
  | 'OTHER_GAME'
  | 'OTHER_PARTICIPANTS'
  | 'ALREADY_PLAYED'
  | 'OTHER_TENANT'

export interface TournamentTable {
  readonly venueId: string
  readonly tableId: string
}

export interface Tournament {
  readonly id: string
  readonly organizationId: string
  readonly venueIds: readonly string[]
  readonly gameTypeId: string
  readonly name: string
  readonly description?: string
  readonly status: TournamentStatus
  readonly format: TournamentFormat
  readonly scoring: {
    readonly win: number
    readonly draw: number
    readonly loss: number
    readonly tiebreakers: readonly TournamentTiebreaker[]
  }
  readonly participantKind: 'PLAYER' | 'SQUAD'
  readonly squadSize: number
  readonly minParticipants: number
  readonly maxParticipants?: number
  readonly registeredCount: number
  readonly currentRound?: number
  readonly startsAt?: string
  readonly registrationClosesAt?: string
  readonly createdAt: string
  readonly startedAt?: string
  readonly completedAt?: string
}

export interface TournamentRegistration {
  readonly id: string
  readonly tournamentId: string
  readonly participantId: string
  readonly displayName: string
  readonly members: readonly { readonly playerId: string; readonly displayName: string }[]
  readonly seed?: number
  readonly registeredAt: string
}

export interface TournamentMatch {
  readonly id: string
  readonly tournamentId: string
  readonly round: number
  readonly slot: number
  readonly thirdPlace?: boolean
  readonly status: TournamentMatchStatus
  readonly sides: readonly {
    readonly side: TournamentSide
    readonly participantId?: string
    readonly displayName?: string
  }[]
  readonly table?: TournamentTable
  readonly result?: {
    readonly source: 'MATCH' | 'MANUAL' | 'BYE'
    readonly winnerSide?: TournamentSide
    readonly redScore: number
    readonly blueScore: number
    readonly matchId?: string
    readonly venueId?: string
    readonly tableId?: string
    readonly completedAt: string
  }
}

export interface TournamentRejectedResult {
  readonly matchId: string
  readonly tournamentMatchId: string
  readonly reason: TournamentRejectionReason
  readonly venueId?: string
  readonly tableId?: string
  readonly gameTypeId?: string
  readonly winnerSide?: TournamentSide
  readonly redParticipantId?: string
  readonly blueParticipantId?: string
  readonly redScore: number
  readonly blueScore: number
  readonly endedAt: string
  readonly receivedAt: string
}

export interface TournamentStanding {
  readonly rank: number
  readonly participantId: string
  readonly displayName: string
  readonly played: number
  readonly wins: number
  readonly draws: number
  readonly losses: number
  readonly points: number
  readonly scoreFor: number
  readonly scoreAgainst: number
  readonly eliminatedInRound?: number
}

export interface TournamentFilters {
  readonly status?: TournamentStatus
  readonly gameTypeId?: string
  readonly venueId?: string
  readonly organizationId?: string
  readonly mine?: boolean
  readonly limit?: number
  readonly offset?: number
}

export interface TournamentMatchFilters {
  readonly round?: number
  readonly status?: TournamentMatchStatus
  readonly participantId?: string
  readonly venueId?: string
  readonly limit?: number
  readonly offset?: number
}

export interface TournamentCreateRequest {
  readonly organizationId: string
  readonly venueIds: readonly string[]
  readonly gameTypeId: string
  readonly name: string
  readonly description?: string
  readonly format: TournamentSupportedFormat
  readonly minParticipants: number
  readonly maxParticipants?: number
  readonly startsAt?: string
  readonly registrationClosesAt?: string
}

export interface TournamentUpdateRequest {
  readonly venueIds?: readonly string[]
  readonly gameTypeId?: string
  readonly name?: string
  readonly description?: string | null
  readonly format?: TournamentSupportedFormat
  readonly minParticipants?: number
  readonly maxParticipants?: number | null
  readonly startsAt?: string | null
  readonly registrationClosesAt?: string | null
}

export interface TournamentRegistrationRequest {
  readonly displayName: string
  readonly members?: readonly {
    readonly playerId: string
    readonly displayName: string
  }[]
}

export interface TournamentManualResult {
  readonly redScore: number
  readonly blueScore: number
  readonly winnerSide?: TournamentSide
}

export interface TournamentRepository {
  listTournaments(filters?: TournamentFilters): Promise<readonly Tournament[]>
  getTournament(tournamentId: string): Promise<Tournament | undefined>
  listRegistrations(
    tournamentId: string,
    pagination?: Pick<TournamentFilters, 'limit' | 'offset'>,
  ): Promise<readonly TournamentRegistration[]>
  listMatches(
    tournamentId: string,
    filters?: TournamentMatchFilters,
  ): Promise<readonly TournamentMatch[]>
  getMatch(
    tournamentId: string,
    tournamentMatchId: string,
  ): Promise<TournamentMatch | undefined>
  getStandings(tournamentId: string): Promise<readonly TournamentStanding[]>
  createTournament(
    request: TournamentCreateRequest,
    idempotencyKey?: string,
  ): Promise<Tournament>
  updateTournament(
    tournamentId: string,
    changes: TournamentUpdateRequest,
  ): Promise<Tournament>
  deleteTournament(tournamentId: string): Promise<void>
  publishTournament(tournamentId: string): Promise<Tournament>
  startTournament(tournamentId: string): Promise<Tournament>
  cancelTournament(tournamentId: string): Promise<Tournament>
  registerParticipant(
    tournamentId: string,
    request: TournamentRegistrationRequest,
  ): Promise<TournamentRegistration>
  updateRegistrationSeed(
    tournamentId: string,
    registrationId: string,
    seed: number | null,
  ): Promise<TournamentRegistration>
  withdrawRegistration(tournamentId: string, registrationId: string): Promise<void>
  setMatchResult(
    tournamentId: string,
    tournamentMatchId: string,
    result: TournamentManualResult,
  ): Promise<TournamentMatch>
  putMatchOnTable(
    tournamentId: string,
    tournamentMatchId: string,
    table: TournamentTable,
  ): Promise<TournamentMatch>
  freeMatchTable(tournamentId: string, tournamentMatchId: string): Promise<TournamentMatch>
  listRejectedResults(
    tournamentId: string,
    pagination?: Pick<TournamentFilters, 'limit' | 'offset'>,
  ): Promise<readonly TournamentRejectedResult[]>
}
