import { useState } from 'react'
import { useMutation, useQuery, useQueryClient, type UseQueryResult } from '@tanstack/react-query'
import { Button, Card, Input } from '@ui'
import type {
  Tournament,
  TournamentMatch,
  TournamentManualResult,
  TournamentRegistration,
  TournamentStanding,
  TournamentUpdateRequest,
} from '@domain/tournament/TournamentRepository'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'
import { TournamentCreateForm } from './TournamentCreateForm'
import { fromDateTimeInput, toDateTimeInput, tournamentLimitsError } from './tournamentFields'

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
      title="Gestione Tornei"
      description="Consulta e gestisci tornei, iscrizioni, partite e classifiche."
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-[var(--cg-color-label-secondary)]">
          I comandi richiedono un ruolo autorizzato per l’organizzazione.
        </p>
        <Button type="button" onClick={() => setCreating((current) => !current)}>
          {creating ? 'Chiudi' : 'Crea torneo'}
        </Button>
      </div>
      {creating && (
        <TournamentCreateForm
          tournaments={tournaments}
          catalog={catalog}
          organizationId={consoleSessionQuery.data?.user.organizationId}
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
      {tournamentsQuery.isPending ? (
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
        <div className="grid gap-6 lg:grid-cols-[minmax(16rem,0.8fr)_minmax(0,1.5fr)]">
          <Card elevated className="space-y-3">
            <h2 className="text-lg font-semibold">Tornei</h2>
            <ul className="space-y-2">
              {tournamentsQuery.data.map((tournament) => (
                <li key={tournament.id}>
                  <button
                    type="button"
                    aria-pressed={activeTournamentId === tournament.id}
                    onClick={() => {
                      setSelectedId(tournament.id)
                      setSelectedMatchId('')
                    }}
                    className={`w-full rounded-xl border p-3 text-left transition ${
                      activeTournamentId === tournament.id
                        ? 'border-[var(--cg-color-accent)] bg-[var(--cg-color-accent-tinted)]'
                        : 'border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-grouped)]'
                    }`}
                  >
                    <span className="block font-semibold">{tournament.name}</span>
                    <span className="mt-1 block text-xs text-[var(--cg-color-label-secondary)]">
                      {tournament.status} · {tournament.registeredCount} iscritti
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
                      <p className="text-xs font-semibold uppercase tracking-wide text-[var(--cg-color-accent-label)]">
                        {tournamentQuery.data.status}
                      </p>
                      <h2 className="mt-1 text-xl font-bold">{tournamentQuery.data.name}</h2>
                      {tournamentQuery.data.description && (
                        <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                          {tournamentQuery.data.description}
                        </p>
                      )}
                    </div>
                    <span className="rounded-full bg-[var(--cg-color-bg-grouped)] px-3 py-1 text-xs">
                      {formatLabel(tournamentQuery.data.format.type)}
                    </span>
                  </div>
                  <p className="text-sm text-[var(--cg-color-label-secondary)]">
                    {tournamentQuery.data.registeredCount} / {tournamentQuery.data.maxParticipants ?? '∞'} partecipanti
                    {' · '}minimo {tournamentQuery.data.minParticipants}
                    {tournamentQuery.data.currentRound !== undefined &&
                      ` · turno ${tournamentQuery.data.currentRound}`}
                  </p>
                </Card>
                <Card elevated>
                  <TournamentActions
                    key={activeTournamentId}
                    tournament={tournamentQuery.data}
                    pending={lifecycleMutation.isPending || updateMutation.isPending}
                    onAction={(action) => {
                      setCommandSuccess(undefined)
                      lifecycleMutation.mutate({ action, tournamentId: activeTournamentId })
                    }}
                    onUpdate={(changes) => updateMutation.mutate(changes)}
                  />
                </Card>

                <Card elevated className="space-y-4">
                  <nav aria-label="Dati torneo" className="flex flex-wrap gap-2">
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
                        className={activePanel === panel ? 'cg-button cg-button-primary' : 'cg-button cg-button-secondary'}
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
                      resultMutation.isPending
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
                  />
                </Card>
              </>
            )}
          </div>
        </div>
      )}
      <p className="text-xs text-[var(--cg-color-label-secondary)]">
        Il servizio supporta eliminazione singola e Round Robin. Swiss è definito dal contratto ma non è ancora supportato dal backend.
      </p>
    </AdminSectionShell>
  )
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
        {tournamentStatus === 'REGISTRATION_OPEN' && (
          <form
            className="space-y-3 rounded-xl bg-[var(--cg-color-bg-grouped)] p-3"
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
                  label={`Player ID membro ${index + 1}`}
                  value={registrationMembers[index]?.playerId ?? ''}
                  onChange={(event) => onRegistrationMemberChange(index, 'playerId', event.target.value)}
                  required
                />
                <Input
                  label={`Nome membro ${index + 1}`}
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
                  {registration.seed === undefined ? 'Seed non assegnato' : `Seed ${registration.seed}`}
                </span>
                {(tournamentStatus === 'DRAFT' || tournamentStatus === 'REGISTRATION_OPEN') && (
                  <div className="flex gap-2">
                    <Input
                      aria-label={`Seed per ${registration.displayName}`}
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
                      Imposta seed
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
    return matches?.length ? (
      <>
        <ul className="space-y-2">
          {matches.map((match) => (
            <li key={match.id} className="rounded-xl bg-[var(--cg-color-bg-grouped)] p-3 text-sm">
              <button
                type="button"
                aria-expanded={selectedMatchId === match.id}
                onClick={() => onSelectMatch(selectedMatchId === match.id ? '' : match.id)}
                className="w-full text-left"
              >
                <span className="flex flex-wrap justify-between gap-2">
                  <span className="font-medium">Turno {match.round} · {match.status}</span>
                  {match.result && <span>{match.result.redScore} – {match.result.blueScore}</span>}
                </span>
                <span className="mt-1 block text-[var(--cg-color-label-secondary)]">
                  {match.sides.find((side) => side.side === 'RED')?.displayName ?? 'Rosso'}
                  {' vs '}
                  {match.sides.find((side) => side.side === 'BLUE')?.displayName ?? 'Blu'}
                </span>
              </button>
            </li>
          ))}
        </ul>
        {selectedMatchId && (
          <div className="rounded-xl border border-[var(--cg-color-border-subtle)] p-3">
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
                  Turno {tournamentMatchQuery.data.round} · {tournamentMatchQuery.data.status}
                </p>
                {tournamentMatchQuery.data.result && (
                  <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                    Risultato: {tournamentMatchQuery.data.result.redScore} – {tournamentMatchQuery.data.result.blueScore}
                    {' · '}fonte {tournamentMatchQuery.data.result.source}
                  </p>
                )}
                {tournamentMatchQuery.data.status === 'READY' && (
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
                      label="Punteggio rosso"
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
                      label="Punteggio blu"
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
                      disabled={pending || (
                        !allowDraws &&
                        manualResult.redScore !== '' &&
                        manualResult.blueScore !== '' &&
                        Number(manualResult.redScore) === Number(manualResult.blueScore)
                      )}
                    >
                      Registra risultato manuale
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
  pending,
  onAction,
  onUpdate,
}: {
  tournament: Tournament
  pending: boolean
  onAction(action: TournamentAction): void
  onUpdate(changes: TournamentUpdateRequest): void
}) {
  const [name, setName] = useState(tournament.name)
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
    <div className="space-y-3 border-t border-[var(--cg-color-border-subtle)] pt-3">
      {editable && (
        <form
          aria-label="Modifica torneo"
          className="grid gap-3 sm:grid-cols-2"
          onSubmit={(event) => {
            event.preventDefault()
            const limitsError = tournamentLimitsError({
              formatType: tournament.format.type,
              minParticipants,
              maxParticipants,
              startsAt,
              registrationClosesAt,
            })
            setError(limitsError)
            if (limitsError) return
            const changes: TournamentUpdateRequest = {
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
          <Button type="submit" variant="secondary" disabled={pending}>Salva modifiche</Button>
        </form>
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

function formatLabel(value: string): string {
  return value.toLowerCase().replaceAll('_', ' ')
}
