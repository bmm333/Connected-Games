export interface HubState {
  readonly venueId: string
  readonly online: boolean
  readonly since: string
  readonly lastStatusAt?: string
  readonly version?: string
  readonly tables?: readonly string[]
  readonly pendingEvents?: number
  readonly localBroker?: boolean
}

export interface TableActivity {
  readonly tableId: string
  readonly lastEventAt: string
  readonly currentMatchId?: string
}

export interface MonitoringRepository {
  getVenueHub(venueId: string): Promise<HubState | undefined>
  listTablesActivity(venueId: string): Promise<readonly TableActivity[]>
  listHubs(): Promise<readonly HubState[]>
}
