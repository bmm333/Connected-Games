import { useState } from 'react'
import { useMutation, useQuery, useQueryClient, type UseQueryResult } from '@tanstack/react-query'
import { tournamentResultText, TOURNAMENT_MATCH_STATUS_LABELS, TOURNAMENT_STATUS_LABELS } from '@shared/lib/tournamentStatus'
import { Button, Card, Input } from '@ui'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { VenueSummary } from '@domain/catalog/TableLookup'
import type { UserSession } from '@domain/console/auth/UserSession'
import type {
  Tournament,
  TournamentMatch,
  TournamentManualResult,
  TournamentRegistration,
  TournamentStanding,
  TournamentTable,
  TournamentUpdateRequest,
} from '@domain/tournament/TournamentRepository'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'
import { TournamentCreateForm } from './TournamentCreateForm'
import { TournamentMatchTableForm } from './TournamentMatchTableForm'
import { TournamentRejectedResults } from './TournamentRejectedResults'
import { TournamentVenuePicker, type TournamentVenueOption } from './TournamentVenuePicker'
import { fromDateTimeInput, toDateTimeInput, tournamentLimitsError, tournamentVenuesError } from './tournamentFields'
import { useTournamentPlaces } from './useTournamentPlaces'

type TournamentPanel = 'registrations' | 'matches' | 'standings'
type TournamentAction = 'publish' | 'start' | 'cancel' | 'delete'

export function TournamentManagerView() {
  const { tournaments, catalog, consoleAuth } = useConsoleDependencies()
  const queryClient = useQueryClient()
  const [selectedId, setSelectedId] = useState('')
  const [selectedMatchId, setSelectedMatchId] = useState('')
  const [activePanel, setActivePanel] = useState<TournamentPanel>('matches')
  const [creating, setCreating] = useState(false)
  const [commandError, setCommandError] = useState<string>()
  const [commandSuccess, setCommandSuccess] = useState<string>()
  const [registrationName, setRegistrationName] = useState('')
  const [registrationMembers, setRegistrationMembers] = useState([
    { playerId: '', displayName: '' },
  ])
  const [registrationSeed, setRegistrationSeed] = useState<Record<string, string>>({})
  const [manualResult, setManualResult] = useState({ redScore: '', blueScore: '' })
  const consoleSessionQuery = useQuery({
    queryKey: ['console-auth', 'session'],
    queryFn: async () => (await consoleAuth.getCurrentSession()) ?? null,
  })
  const managedVenueIds = consoleSessionQuery.isSuccess ? managedVenues(consoleSessionQuery.data) : []

  const tournamentsQuery = useQuery({
    queryKey: ['tournaments'],
    queryFn: () => tournaments.listTournaments({ limit: 100 }),
  })

  const activeTournamentId = selectedId || tournamentsQuery.data?.[0]?.id || ''

  const tournamentQuery = useQuery({
    queryKey: ['tournament', activeTournamentId],
    queryFn: async () => (await tournaments.getTournament(activeTournamentId)) ?? null,
    enabled: Boolean(activeTournamentId),
  })
  const registrationsQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'registrations'],
    queryFn: () => tournaments.listRegistrations(activeTournamentId, { limit: 100 }),
    enabled: Boolean(activeTournamentId) && activePanel === 'registrations',
  })
  const matchesQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'matches'],
    queryFn: () => tournaments.listMatches(activeTournamentId, { limit: 500 }),
    enabled: Boolean(activeTournamentId) && activePanel === 'matches',
  })
  const standingsQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'standings'],
    queryFn: () => tournaments.getStandings(activeTournamentId),
    enabled: Boolean(activeTournamentId) && activePanel === 'standings',
  })
  const tournamentMatchQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'match', selectedMatchId],
    queryFn: async () => (await tournaments.getMatch(activeTournamentId, selectedMatchId)) ?? null,
    enabled: Boolean(activeTournamentId && selectedMatchId) && activePanel === 'matches',
  })
  const places = useTournamentPlaces(
    catalog,
    tournamentQuery.data?.organizationId ?? '',
    matchesQuery.data?.flatMap(matchVenueIds) ?? [],
  )
  const tournamentVenueIds = tournamentQuery.data?.venueIds ?? []
  const organizes = organizesTournament(managedVenueIds, tournamentVenueIds)
  const tableVenues = tournamentVenueIds.length
    ? tournamentVenueIds
        .filter((venueId) => manages(managedVenueIds, venueId))
        .map((venueId) => ({ id: venueId, name: places.venueName(venueId) }))
    : organizes ? places.venues ?? [] : []
  const lifecycleMutation = useMutation({
    mutationFn: async ({ action, tournamentId }: { action: TournamentAction; tournamentId: string }) => {
      if (action === 'publish') await tournaments.publishTournament(tournamentId)
      else if (action === 'start') await tournaments.startTournament(tournamentId)
      else if (action === 'cancel') await tournaments.cancelTournament(tournamentId)
      else await tournaments.deleteTournament(tournamentId)
    },
    onSuccess: async (_result, { action }) => {
      setCommandError(undefined)
      setCommandSuccess(action === 'delete' ? 'Bozza eliminata.' : 'Operazione completata.')
      if (action === 'delete') {
        setSelectedId('')
        setSelectedMatchId('')
      }
      await queryClient.invalidateQueries({ queryKey: ['tournaments'] })
      await queryClient.invalidateQueries({ queryKey: ['tournament'] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })
  const registrationMutation = useMutation({
    mutationFn: () => tournaments.registerParticipant(activeTournamentId, {
      displayName: registrationName.trim(),
      members: registrationMembers.slice(
        0,
        tournamentQuery.data?.participantKind === 'SQUAD'
          ? tournamentQuery.data.squadSize
          : 1,
      ).map((member) => ({
        playerId: member.playerId.trim(),
        displayName: member.displayName.trim(),
      })),
    }),
    onSuccess: async () => {
      setRegistrationName('')
      setRegistrationMembers([{ playerId: '', displayName: '' }])
      setCommandError(undefined)
      setCommandSuccess('Partecipante iscritto.')
      await queryClient.invalidateQueries({ queryKey: ['tournament', activeTournamentId] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })
  const seedMutation = useMutation({
    mutationFn: ({ registrationId, seed }: { registrationId: string; seed: number | null }) =>
      tournaments.updateRegistrationSeed(activeTournamentId, registrationId, seed),
    onSuccess: async () => {
      setCommandError(undefined)
      setCommandSuccess('Seed aggiornato.')
      await queryClient.invalidateQueries({ queryKey: ['tournament', activeTournamentId, 'registrations'] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })
  const withdrawMutation = useMutation({
    mutationFn: (registrationId: string) =>
      tournaments.withdrawRegistration(activeTournamentId, registrationId),
    onSuccess: async () => {
      setCommandError(undefined)
      setCommandSuccess('Iscrizione ritirata.')
      await queryClient.invalidateQueries({ queryKey: ['tournament', activeTournamentId] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })
  const resultMutation = useMutation({
    mutationFn: (result: TournamentManualResult) =>
      tournaments.setMatchResult(activeTournamentId, selectedMatchId, result),
    onSuccess: async () => {
      setManualResult({ redScore: '', blueScore: '' })
      setCommandError(undefined)
      setCommandSuccess('Risultato registrato.')
      await queryClient.invalidateQueries({ queryKey: ['tournament', activeTournamentId] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })
  const tableMutation = useMutation({
    mutationFn: (table: TournamentTable | null) => table
      ? tournaments.putMatchOnTable(activeTournamentId, selectedMatchId, table)
      : tournaments.freeMatchTable(activeTournamentId, selectedMatchId),
    onSuccess: async (_match, table) => {
      setCommandError(undefined)
      setCommandSuccess(table ? 'Partita assegnata al tavolo.' : 'Tavolo liberato.')
      await queryClient.invalidateQueries({ queryKey: ['tournament', activeTournamentId] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })
  const updateMutation = useMutation({
    mutationFn: (changes: TournamentUpdateRequest) =>
      tournaments.updateTournament(activeTournamentId, changes),
    onSuccess: async () => {
      setCommandError(undefined)
      setCommandSuccess('Torneo aggiornato.')
      await queryClient.invalidateQueries({ queryKey: ['tournaments'] })
      await queryClient.invalidateQueries({ queryKey: ['tournament', activeTournamentId] })
    },
    onError: (reason: Error) => {
      setCommandSuccess(undefined)
      setCommandError(reason.message)
    },
  })

  return (
    <AdminSectionShell
      title="Tornei"
    >
      {!creating && (
        <Button type="button" className="self-start" onClick={() => setCreating(true)}>Crea torneo</Button>
      )}
      {creating && (
        <TournamentCreateForm
          tournaments={tournaments}
          catalog={catalog}
          organizationId={consoleSessionQuery.data?.user.organizationId}
          managedVenueIds={managedVenueIds}
          onCancel={() => setCreating(false)}
          onCreated={(tournamentId) => {
            setCreating(false)
            setSelectedId(tournamentId)
            setActivePanel('matches')
            setCommandSuccess('Bozza creata.')
            setCommandError(undefined)
            void queryClient.invalidateQueries({ queryKey: ['tournaments'] })
          }}
        />
      )}
      {commandError && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{commandError}</p>}
      {commandSuccess && <p role="status" className="text-sm text-[var(--cg-color-status-success)]">{commandSuccess}</p>}
      {creating ? null : tournamentsQuery.isPending ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento tornei…</p></Card>
      ) : tournamentsQuery.isError ? (
        <Card elevated className="space-y-3">
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            {tournamentsQuery.error.message || 'Impossibile caricare i tornei.'}
          </p>
          <button type="button" className="cg-button cg-button-secondary" onClick={() => void tournamentsQuery.refetch()}>
            Riprova
          </button>
        </Card>
      ) : tournamentsQuery.data.length === 0 ? (
        <Card elevated>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            Nessun torneo visibile per questa sessione.
          </p>
        </Card>
      ) : (
        <div className="grid grid-cols-[minmax(0,1fr)] gap-6 lg:grid-cols-[minmax(16rem,0.8fr)_minmax(0,1.5fr)]">
          <Card elevated>
            <ul>
              {tournamentsQuery.data.map((tournament) => (
                <li key={tournament.id}>
                  <button
                    type="button"
                    aria-pressed={activeTournamentId === tournament.id}
                    onClick={() => {
                      setSelectedId(tournament.id)
                      setSelectedMatchId('')
                    }}
                    className={`cg-list-choice ${
                      activeTournamentId === tournament.id
                        ? 'is-active'
                        : ''
                    }`}
                  >
                    <span className="block font-semibold">{tournament.name}</span>
                    <span className="mt-1 block text-xs text-[var(--cg-color-label-secondary)]">
                      {TOURNAMENT_STATUS_LABELS[tournament.status]} · {tournament.registeredCount} iscritti
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </Card>

          <div className="space-y-4">
            {tournamentQuery.isPending ? (
              <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento dettaglio…</p></Card>
            ) : tournamentQuery.isError ? (
              <Card elevated className="space-y-3">
                <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                  {tournamentQuery.error.message || 'Impossibile caricare il torneo.'}
                </p>
                <button type="button" className="cg-button cg-button-secondary" onClick={() => void tournamentQuery.refetch()}>
                  Riprova
                </button>
              </Card>
            ) : !tournamentQuery.data ? (
              <Card elevated><p role="status">Il torneo selezionato non è più disponibile.</p></Card>
            ) : (
              <>
                <Card elevated className="space-y-3">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <h2 className="text-xl font-bold">{tournamentQuery.data.name}</h2>
                      {tournamentQuery.data.description && (
                        <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                          {tournamentQuery.data.description}
                        </p>
                      )}
                    </div>
                    <span className="text-sm text-[var(--cg-color-label-secondary)]">
                      {TOURNAMENT_STATUS_LABELS[tournamentQuery.data.status]} · {FORMAT_LABELS[tournamentQuery.data.format.type]}
                    </span>
                  </div>
                  <p className="text-sm text-[var(--cg-color-label-secondary)]">
                    {tournamentQuery.data.registeredCount} iscritti
                    {tournamentQuery.data.maxParticipants !== undefined && ` su ${tournamentQuery.data.maxParticipants}`}
                    {`, minimo ${tournamentQuery.data.minParticipants}`}
                    {tournamentQuery.data.currentRound !== undefined &&
                      `, turno ${tournamentQuery.data.currentRound}`}
                  </p>
                  <p className="text-sm text-[var(--cg-color-label-secondary)]">
                    {tournamentVenueIds.length
                      ? `Locali: ${tournamentVenueIds.map(places.venueName).join(', ')}`
                      : 'Tutti i locali dell’organizzazione'}
                  </p>
                  {organizes && (
                    <TournamentActions
                      key={activeTournamentId}
                      tournament={tournamentQuery.data}
                      venueOptions={editableVenues(places.venues, managedVenueIds, tournamentVenueIds)}
                      pending={lifecycleMutation.isPending || updateMutation.isPending}
                      onAction={(action) => {
                        setCommandSuccess(undefined)
                        lifecycleMutation.mutate({ action, tournamentId: activeTournamentId })
                      }}
                      onUpdate={(changes) => updateMutation.mutate(changes)}
                    />
                  )}
                </Card>

                <Card elevated className="space-y-4">
                  <nav aria-label="Dati torneo" className="cg-tabs">
                    {([
                      ['matches', 'Partite'],
                      ['registrations', 'Iscrizioni'],
                      ['standings', 'Classifica'],
                    ] as const).map(([panel, label]) => (
                      <button
                        key={panel}
                        type="button"
                        aria-pressed={activePanel === panel}
                        onClick={() => setActivePanel(panel)}
                        className="cg-tab"
                      >
                        {label}
                      </button>
                    ))}
                  </nav>
                  <TournamentPanelContent
                    panel={activePanel}
                    registrationsQuery={registrationsQuery}
                    matchesQuery={matchesQuery}
                    standingsQuery={standingsQuery}
                    selectedMatchId={selectedMatchId}
                    onSelectMatch={setSelectedMatchId}
                    tournamentMatchQuery={tournamentMatchQuery}
                    tournamentId={activeTournamentId}
                    tournamentStatus={tournamentQuery.data.status}
                    catalog={catalog}
                    gameTypeId={tournamentQuery.data.gameTypeId}
                    organizes={organizes}
                    managedVenueIds={managedVenueIds}
                    tableVenues={tableVenues}
                    placeText={places.placeText}
                    allowDraws={tournamentQuery.data.format.type === 'ROUND_ROBIN'}
                    participantKind={tournamentQuery.data.participantKind}
                    squadSize={tournamentQuery.data.squadSize}
                    registrationName={registrationName}
                    registrationMembers={registrationMembers}
                    registrationSeed={registrationSeed}
                    manualResult={manualResult}
                    pending={
                      registrationMutation.isPending ||
                      seedMutation.isPending ||
                      withdrawMutation.isPending ||
                      resultMutation.isPending ||
                      tableMutation.isPending
                    }
                    onRegistrationNameChange={setRegistrationName}
                    onRegistrationMemberChange={(index, field, value) => {
                      setRegistrationMembers((current) => {
                        const next = Array.from(
                          { length: Math.max(current.length, index + 1) },
                          (_, memberIndex) => current[memberIndex] ?? { playerId: '', displayName: '' },
                        )
                        next[index] = { ...next[index], [field]: value }
                        return next
                      })
                    }}
                    onRegistrationSeedChange={(id, seed) => setRegistrationSeed((current) => ({
                      ...current,
                      [id]: seed,
                    }))}
                    onRegister={() => registrationMutation.mutate()}
                    onUpdateSeed={(registrationId, seed) => seedMutation.mutate({ registrationId, seed })}
                    onWithdraw={(registrationId) => withdrawMutation.mutate(registrationId)}
                    onManualResultChange={setManualResult}
                    onSetResult={(result) => resultMutation.mutate(result)}
                    onPutOnTable={(table) => tableMutation.mutate(table)}
                    onFreeTable={() => tableMutation.mutate(null)}
                  />
                </Card>
                {tournamentQuery.data.status !== 'DRAFT' && tournamentQuery.data.status !== 'REGISTRATION_OPEN' && (
                  <TournamentRejectedResults
                    key={activeTournamentId}
                    tournaments={tournaments}
                    catalog={catalog}
                    tournamentId={activeTournamentId}
                    organizationId={tournamentQuery.data.organizationId}
                    matchName={(tournamentMatchId) => {
                      const match = matchesQuery.data?.find((item) => item.id === tournamentMatchId)
                      return match && `${sideName(match, 'RED')} – ${sideName(match, 'BLUE')}`
                    }}
                  />
                )}
              </>
            )}
          </div>
        </div>
      )}
    </AdminSectionShell>
  )
}

function sideName(match: TournamentMatch, side: 'RED' | 'BLUE'): string {
  return match.sides.find((item) => item.side === side)?.displayName ?? 'Da definire'
}

function managedVenues(session: UserSession | null | undefined): readonly string[] | undefined {
  if (!session || session.role === 'platform_admin') return undefined
  return session.user.venueIds ?? (session.user.venueId ? [session.user.venueId] : [])
}

function manages(managedVenueIds: readonly string[] | undefined, venueId: string): boolean {
  return managedVenueIds === undefined || managedVenueIds.includes(venueId)
}

function organizesTournament(
  managedVenueIds: readonly string[] | undefined,
  venueIds: readonly string[],
): boolean {
  return managedVenueIds === undefined ||
    (venueIds.length > 0 && venueIds.every((venueId) => managedVenueIds.includes(venueId)))
}

function matchVenueIds(match: TournamentMatch): string[] {
  return [
    ...(match.table ? [match.table.venueId] : []),
    ...(match.result?.venueId ? [match.result.venueId] : []),
  ]
}

function matchPlace(
  match: TournamentMatch,
  placeText: (venueId: string, tableId: string) => string,
): string | undefined {
  if (match.status === 'READY') {
    return match.table ? placeText(match.table.venueId, match.table.tableId) : 'Nessun tavolo'
  }
  if (match.result?.venueId && match.result.tableId) {
    return placeText(match.result.venueId, match.result.tableId)
  }
  return undefined
}

function editableVenues(
  venues: readonly VenueSummary[] | undefined,
  managedVenueIds: readonly string[] | undefined,
  venueIds: readonly string[],
): TournamentVenueOption[] {
  return [
    ...(venues ?? []).filter((venue) =>
      managedVenueIds === undefined || managedVenueIds.includes(venue.id) || venueIds.includes(venue.id),
    ),
    ...venueIds
      .filter((venueId) => !venues?.some((venue) => venue.id === venueId))
      .map((venueId) => ({ id: venueId, name: venueId })),
  ]
}

function TournamentPanelContent({
  panel,
  registrationsQuery,
  matchesQuery,
  standingsQuery,
  selectedMatchId,
  onSelectMatch,
  tournamentMatchQuery,
  tournamentId,
  tournamentStatus,
  catalog,
  gameTypeId,
  organizes,
  managedVenueIds,
  tableVenues,
  placeText,
  allowDraws,
  participantKind,
  squadSize,
  registrationName,
  registrationMembers,
  registrationSeed,
  manualResult,
  pending,
  onRegistrationNameChange,
  onRegistrationMemberChange,
  onRegistrationSeedChange,
  onRegister,
  onUpdateSeed,
  onWithdraw,
  onManualResultChange,
  onSetResult,
  onPutOnTable,
  onFreeTable,
}: {
  panel: TournamentPanel
  registrationsQuery: UseQueryResult<readonly TournamentRegistration[], Error>
  matchesQuery: UseQueryResult<readonly TournamentMatch[], Error>
  standingsQuery: UseQueryResult<readonly TournamentStanding[], Error>
  selectedMatchId: string
  onSelectMatch(matchId: string): void
  tournamentMatchQuery: UseQueryResult<TournamentMatch | null, Error>
  tournamentId: string
  tournamentStatus: Tournament['status']
  catalog: SimulatorCatalogRepository
  gameTypeId: string
  organizes: boolean
  managedVenueIds: readonly string[] | undefined
  tableVenues: readonly { id: string; name: string }[]
  placeText(venueId: string, tableId: string): string
  allowDraws: boolean
  participantKind: Tournament['participantKind']
  squadSize: number
  registrationName: string
  registrationMembers: readonly { playerId: string; displayName: string }[]
  registrationSeed: Record<string, string>
  manualResult: { redScore: string; blueScore: string }
  pending: boolean
  onRegistrationNameChange(value: string): void
  onRegistrationMemberChange(
    index: number,
    field: 'playerId' | 'displayName',
    value: string,
  ): void
  onRegistrationSeedChange(registrationId: string, value: string): void
  onRegister(): void
  onUpdateSeed(registrationId: string, seed: number | null): void
  onWithdraw(registrationId: string): void
  onManualResultChange(result: { redScore: string; blueScore: string }): void
  onSetResult(result: TournamentManualResult): void
  onPutOnTable(table: TournamentTable): void
  onFreeTable(): void
}) {
  const query = panel === 'registrations'
    ? registrationsQuery
    : panel === 'matches' ? matchesQuery : standingsQuery

  if (query.isPending) {
    return <p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento dati…</p>
  }
  if (query.isError) {
    return (
      <div className="space-y-3">
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
          {query.error.message || 'Impossibile caricare i dati del torneo.'}
        </p>
        <button type="button" className="cg-button cg-button-secondary" onClick={() => void query.refetch()}>
          Riprova
        </button>
      </div>
    )
  }

  if (panel === 'registrations') {
    const registrations = registrationsQuery.data
    return (
      <div className="space-y-4">
        {organizes && tournamentStatus === 'REGISTRATION_OPEN' && (
          <form
            className="space-y-3 border-t border-[var(--cg-color-border-subtle)] py-3"
            onSubmit={(event) => {
              event.preventDefault()
              onRegister()
            }}
          >
            <Input
              label={participantKind === 'SQUAD' ? 'Nome squadra' : 'Nome partecipante'}
              value={registrationName}
              onChange={(event) => onRegistrationNameChange(event.target.value)}
              required
            />
            {Array.from({ length: participantKind === 'SQUAD' ? squadSize : 1 }, (_, index) => (
              <div key={index} className="grid gap-3 sm:grid-cols-2">
                <Input
                  label={`ID giocatore ${index + 1}`}
                  value={registrationMembers[index]?.playerId ?? ''}
                  onChange={(event) => onRegistrationMemberChange(index, 'playerId', event.target.value)}
                  required
                />
                <Input
                  label={`Nome giocatore ${index + 1}`}
                  value={registrationMembers[index]?.displayName ?? ''}
                  onChange={(event) => onRegistrationMemberChange(index, 'displayName', event.target.value)}
                  required
                />
              </div>
            ))}
            <Button type="submit" disabled={pending || !tournamentId}>
              Iscrivi partecipante
            </Button>
          </form>
        )}
        {registrations?.length ? (
          <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
            {registrations.map((registration) => (
              <li key={registration.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                <span className="font-medium">{registration.displayName}</span>
                <span className="text-[var(--cg-color-label-secondary)]">
                  {registration.seed === undefined ? 'Non è testa di serie' : `Testa di serie ${registration.seed}`}
                </span>
                {organizes && (tournamentStatus === 'DRAFT' || tournamentStatus === 'REGISTRATION_OPEN') && (
                  <div className="grid w-full grid-cols-[minmax(0,1fr)_auto_auto] gap-2 sm:w-auto">
                    <Input
                      aria-label={`Testa di serie per ${registration.displayName}`}
                      type="number"
                      min={1}
                      value={registrationSeed[registration.id] ?? registration.seed ?? ''}
                      onChange={(event) => onRegistrationSeedChange(registration.id, event.target.value)}
                    />
                    <Button
                      type="button"
                      variant="secondary"
                      disabled={pending}
                      onClick={() => {
                        const value = registrationSeed[registration.id] ?? ''
                        onUpdateSeed(registration.id, value.trim() ? Number(value) : null)
                      }}
                    >
                      Salva
                    </Button>
                    {tournamentStatus === 'REGISTRATION_OPEN' && (
                      <Button
                        type="button"
                        variant="secondary"
                        disabled={pending}
                        onClick={() => onWithdraw(registration.id)}
                      >
                        Ritira
                      </Button>
                    )}
                  </div>
                )}
              </li>
            ))}
          </ul>
        ) : <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna iscrizione.</p>}
      </div>
    )
  }

  if (panel === 'matches') {
    const matches = matchesQuery.data
    const table = tournamentMatchQuery.data?.table
    const managesTable = organizes || (table !== undefined && manages(managedVenueIds, table.venueId))
    const canPut = tournamentMatchQuery.data?.status === 'READY' && tableVenues.length > 0
    return matches?.length ? (
      <>
        <ul>
          {matches.map((match) => {
            const place = matchPlace(match, placeText)
            return (
              <li key={match.id} className="border-t border-[var(--cg-color-border-subtle)] py-3 text-sm">
                <button
                  type="button"
                  aria-expanded={selectedMatchId === match.id}
                  onClick={() => onSelectMatch(selectedMatchId === match.id ? '' : match.id)}
                  className="w-full cursor-pointer text-left"
                >
                  <span className="flex flex-wrap justify-between gap-2">
                    <span className="font-semibold">
                      {sideName(match, 'RED')}
                      {' – '}
                      {sideName(match, 'BLUE')}
                    </span>
                    {match.result && (
                      <span className="font-semibold tabular-nums">{tournamentResultText(match.result)}</span>
                    )}
                  </span>
                  <span className="mt-1 block text-[var(--cg-color-label-secondary)]">
                    Turno {match.round} · {TOURNAMENT_MATCH_STATUS_LABELS[match.status]}
                    {place && ` · ${place}`}
                  </span>
                </button>
              </li>
            )
          })}
        </ul>
        {selectedMatchId && (
          <div className="border-t border-[var(--cg-color-border-subtle)] py-3">
            {tournamentMatchQuery.isPending ? (
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento incontro…</p>
            ) : tournamentMatchQuery.isError ? (
              <div className="space-y-2">
                <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                  {tournamentMatchQuery.error.message}
                </p>
                <button type="button" className="cg-button cg-button-secondary" onClick={() => void tournamentMatchQuery.refetch()}>
                  Riprova
                </button>
              </div>
            ) : !tournamentMatchQuery.data ? (
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Incontro non più disponibile.</p>
            ) : (
              <>
                <p className="font-semibold">
                  Turno {tournamentMatchQuery.data.round} · {TOURNAMENT_MATCH_STATUS_LABELS[tournamentMatchQuery.data.status]}
                </p>
                {tournamentMatchQuery.data.status === 'READY' && (
                  <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                    {tournamentMatchQuery.data.table
                      ? `Tavolo: ${placeText(tournamentMatchQuery.data.table.venueId, tournamentMatchQuery.data.table.tableId)}`
                      : 'Nessun tavolo'}
                  </p>
                )}
                {tournamentMatchQuery.data.result && (
                  <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                    Risultato: {tournamentResultText(tournamentMatchQuery.data.result)}
                    {RESULT_SOURCE_LABELS[tournamentMatchQuery.data.result.source]}
                  </p>
                )}
                {tournamentMatchQuery.data.result?.venueId && tournamentMatchQuery.data.result.tableId && (
                  <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                    Giocata presso {placeText(tournamentMatchQuery.data.result.venueId, tournamentMatchQuery.data.result.tableId)}
                  </p>
                )}
                {tournamentStatus === 'IN_PROGRESS' &&
                  (canPut || (tournamentMatchQuery.data.table && !tournamentMatchQuery.data.result)) && (
                  <TournamentMatchTableForm
                    key={tournamentMatchQuery.data.id}
                    catalog={catalog}
                    match={tournamentMatchQuery.data}
                    venues={tableVenues}
                    gameTypeId={gameTypeId}
                    canPut={canPut}
                    canChange={!table || managesTable}
                    pending={pending}
                    onPutOnTable={onPutOnTable}
                    onFreeTable={onFreeTable}
                  />
                )}
                {tournamentStatus === 'IN_PROGRESS' && tournamentMatchQuery.data.status === 'READY' && managesTable && (
                  <form
                    className="mt-4 grid gap-3 sm:grid-cols-2"
                    onSubmit={(event) => {
                      event.preventDefault()
                      const redScore = Number(manualResult.redScore)
                      const blueScore = Number(manualResult.blueScore)
                      onSetResult({
                        redScore,
                        blueScore,
                        ...(redScore === blueScore
                          ? {}
                          : { winnerSide: redScore > blueScore ? 'RED' : 'BLUE' }),
                      })
                    }}
                  >
                    <Input
                      label={`Punteggio di ${sideName(tournamentMatchQuery.data, 'RED')}`}
                      type="number"
                      min={0}
                      value={manualResult.redScore}
                      onChange={(event) => onManualResultChange({
                        ...manualResult,
                        redScore: event.target.value,
                      })}
                      required
                    />
                    <Input
                      label={`Punteggio di ${sideName(tournamentMatchQuery.data, 'BLUE')}`}
                      type="number"
                      min={0}
                      value={manualResult.blueScore}
                      onChange={(event) => onManualResultChange({
                        ...manualResult,
                        blueScore: event.target.value,
                      })}
                      required
                    />
                    <Button
                      type="submit"
                      className="justify-self-start"
                      disabled={pending || (
                        !allowDraws &&
                        manualResult.redScore !== '' &&
                        manualResult.blueScore !== '' &&
                        Number(manualResult.redScore) === Number(manualResult.blueScore)
                      )}
                    >
                      Registra risultato
                    </Button>
                    {!allowDraws &&
                      manualResult.redScore !== '' &&
                      manualResult.blueScore !== '' &&
                      Number(manualResult.redScore) === Number(manualResult.blueScore) && (
                        <p role="status" className="text-sm text-[var(--cg-color-label-secondary)] sm:col-span-2">
                          Un torneo a eliminazione singola non ammette pareggi.
                        </p>
                      )}
                  </form>
                )}
              </>
            )}
          </div>
        )}
      </>
    ) : <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna partita generata.</p>
  }

  const standings = standingsQuery.data
  return standings?.length ? (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead className="text-xs text-[var(--cg-color-label-secondary)]">
          <tr>
            <th className="p-2">Pos.</th>
            <th className="p-2">Partecipante</th>
            <th className="p-2">Pt.</th>
            <th className="p-2">G</th>
            <th className="p-2">V</th>
            <th className="p-2">N</th>
            <th className="p-2">P</th>
            <th className="p-2">GF</th>
            <th className="p-2">GS</th>
          </tr>
        </thead>
        <tbody>
          {standings.map((standing) => (
            <tr key={standing.participantId} className="border-t border-[var(--cg-color-border-subtle)]">
              <td className="p-2">{standing.rank}</td>
              <td className="p-2 font-medium">{standing.displayName}</td>
              <td className="p-2">{standing.points}</td>
              <td className="p-2">{standing.played}</td>
              <td className="p-2">{standing.wins}</td>
              <td className="p-2">{standing.draws}</td>
              <td className="p-2">{standing.losses}</td>
              <td className="p-2">{standing.scoreFor}</td>
              <td className="p-2">{standing.scoreAgainst}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  ) : <p className="text-sm text-[var(--cg-color-label-secondary)]">Classifica non ancora disponibile.</p>
}

function TournamentActions({
  tournament,
  venueOptions,
  pending,
  onAction,
  onUpdate,
}: {
  tournament: Tournament
  venueOptions: readonly TournamentVenueOption[]
  pending: boolean
  onAction(action: TournamentAction): void
  onUpdate(changes: TournamentUpdateRequest): void
}) {
  const tournamentVenueIds = tournament.venueIds ?? []
  const [name, setName] = useState(tournament.name)
  const [venueIds, setVenueIds] = useState<readonly string[]>(tournamentVenueIds)
  const [description, setDescription] = useState(tournament.description ?? '')
  const [minParticipants, setMinParticipants] = useState(String(tournament.minParticipants))
  const [maxParticipants, setMaxParticipants] = useState(
    tournament.maxParticipants === undefined ? '' : String(tournament.maxParticipants),
  )
  const [startsAt, setStartsAt] = useState(toDateTimeInput(tournament.startsAt))
  const [registrationClosesAt, setRegistrationClosesAt] = useState(
    toDateTimeInput(tournament.registrationClosesAt),
  )
  const [error, setError] = useState<string>()
  // The service accepts changes to these fields until the tournament starts.
  const editable = tournament.status === 'DRAFT' || tournament.status === 'REGISTRATION_OPEN'

  function confirmAndRun(action: 'delete' | 'cancel') {
    const message = action === 'delete'
      ? `Eliminare la bozza "${tournament.name}"? L’operazione non si può annullare.`
      : `Annullare il torneo "${tournament.name}"? Iscrizioni e risultati restano consultabili.`
    if (window.confirm(message)) onAction(action)
  }

  return (
    <div className="space-y-3">
      {editable && (
        <details>
        <summary className="cg-summary">Modifica dati del torneo</summary>
        <form
          aria-label="Modifica torneo"
          className="grid gap-3 py-3 sm:grid-cols-2"
          onSubmit={(event) => {
            event.preventDefault()
            const venuesChanged = venueIds.length !== tournamentVenueIds.length ||
              venueIds.some((venueId) => !tournamentVenueIds.includes(venueId))
            const formError = (venuesChanged ? tournamentVenuesError(venueIds) : undefined) ??
              tournamentLimitsError({
                formatType: tournament.format.type,
                minParticipants,
                maxParticipants,
                startsAt,
                registrationClosesAt,
              })
            setError(formError)
            if (formError) return
            const changes: TournamentUpdateRequest = {
              ...(venuesChanged ? { venueIds } : {}),
              name: name.trim(),
              description: description.trim() || null,
              minParticipants: Number(minParticipants),
              maxParticipants: maxParticipants ? Number(maxParticipants) : null,
              startsAt: fromDateTimeInput(startsAt) ?? null,
              registrationClosesAt: fromDateTimeInput(registrationClosesAt) ?? null,
            }
            onUpdate(changes)
          }}
        >
          <Input
            id="tournament-edit-name"
            label="Nome torneo"
            value={name}
            onChange={(event) => setName(event.target.value)}
            maxLength={120}
            required
          />
          <Input
            id="tournament-edit-description"
            label="Descrizione"
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            maxLength={2000}
          />
          <TournamentVenuePicker
            className="sm:col-span-2"
            venues={venueOptions}
            value={venueIds}
            message={venueOptions.length ? undefined : 'Nessun locale disponibile.'}
            onChange={setVenueIds}
          />
          <Input
            id="tournament-edit-min"
            label="Partecipanti minimi"
            type="number"
            min={2}
            value={minParticipants}
            onChange={(event) => setMinParticipants(event.target.value)}
            required
          />
          <Input
            id="tournament-edit-max"
            label="Partecipanti massimi"
            type="number"
            min={2}
            value={maxParticipants}
            onChange={(event) => setMaxParticipants(event.target.value)}
          />
          <Input
            id="tournament-edit-starts"
            label="Inizio previsto"
            type="datetime-local"
            value={startsAt}
            onChange={(event) => setStartsAt(event.target.value)}
          />
          <Input
            id="tournament-edit-closes"
            label="Chiusura iscrizioni"
            type="datetime-local"
            value={registrationClosesAt}
            onChange={(event) => setRegistrationClosesAt(event.target.value)}
          />
          {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)] sm:col-span-2">{error}</p>}
          <Button type="submit" variant="secondary" className="justify-self-start" disabled={pending}>Salva modifiche</Button>
        </form>
        </details>
      )}
      <div className="flex flex-wrap gap-2">
        {tournament.status === 'DRAFT' && (
          <>
            <Button type="button" disabled={pending} onClick={() => onAction('publish')}>Pubblica iscrizioni</Button>
            <Button type="button" variant="secondary" disabled={pending} onClick={() => confirmAndRun('delete')}>Elimina bozza</Button>
          </>
        )}
        {tournament.status === 'REGISTRATION_OPEN' && (
          <Button type="button" disabled={pending} onClick={() => onAction('start')}>Avvia torneo</Button>
        )}
        {(tournament.status === 'REGISTRATION_OPEN' || tournament.status === 'IN_PROGRESS') && (
          <Button type="button" variant="secondary" disabled={pending} onClick={() => confirmAndRun('cancel')}>Annulla torneo</Button>
        )}
      </div>
    </div>
  )
}

const FORMAT_LABELS = {
  SINGLE_ELIMINATION: 'Eliminazione singola',
  ROUND_ROBIN: 'Girone all’italiana',
} as const

/** Where the result of a match comes from. */
const RESULT_SOURCE_LABELS = {
  MATCH: ', giocata al tavolo',
  MANUAL: ', inserito a mano',
  BYE: '',
} as const
