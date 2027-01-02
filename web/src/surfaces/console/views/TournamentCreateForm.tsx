import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, Card, Input } from '@ui'
import { createUuidV7 } from '@domain/simulator'
import type { TournamentCreateRequest, TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { fromDateTimeInput, tournamentLimitsError, tournamentVenuesError } from './tournamentFields'
import { TournamentVenuePicker } from './TournamentVenuePicker'

export function TournamentCreateForm({
  tournaments,
  catalog,
  organizationId: initialOrganizationId,
  managedVenueIds,
  onCreated,
  onCancel,
}: {
  tournaments: TournamentRepository
  catalog: SimulatorCatalogRepository
  organizationId?: string
  managedVenueIds?: readonly string[]
  onCreated(tournamentId: string): void
  onCancel(): void
}) {
  const [idempotencyKey] = useState(() => createUuidV7())
  const [organizationOverride, setOrganizationOverride] = useState<string>()
  const organizationId = organizationOverride ?? initialOrganizationId ?? ''
  const venuesOrganizationId = organizationId.trim()
  const [formatType, setFormatType] = useState<'SINGLE_ELIMINATION' | 'ROUND_ROBIN'>(
    'SINGLE_ELIMINATION',
  )
  const [roundRobinLegs, setRoundRobinLegs] = useState('1')
  const [seeding, setSeeding] = useState<'MANUAL' | 'RANDOM'>('RANDOM')
  const [thirdPlaceMatch, setThirdPlaceMatch] = useState(false)
  const [venueSelection, setVenueSelection] = useState<readonly string[]>()
  const [gameTypeId, setGameTypeId] = useState('')
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [minParticipants, setMinParticipants] = useState('2')
  const [maxParticipants, setMaxParticipants] = useState('')
  const [startsAt, setStartsAt] = useState('')
  const [registrationClosesAt, setRegistrationClosesAt] = useState('')
  const [error, setError] = useState<string>()
  const [submitting, setSubmitting] = useState(false)
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: () => catalog.listGameTypes(),
  })
  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues', venuesOrganizationId],
    queryFn: () => catalog.listVenues(venuesOrganizationId),
    enabled: Boolean(venuesOrganizationId),
  })
  const selectableVenues = venuesQuery.data?.filter((venue) =>
    managedVenueIds === undefined || managedVenueIds.includes(venue.id),
  ) ?? []
  const venueIds = (venueSelection ?? (selectableVenues.length === 1 ? [selectableVenues[0].id] : []))
    .filter((venueId) => selectableVenues.some((venue) => venue.id === venueId))

  function venuesMessage(): string | undefined {
    if (!venuesOrganizationId) return 'Inserisci l’ID organizzazione per scegliere i locali.'
    if (venuesQuery.isPending) return 'Caricamento locali…'
    if (selectableVenues.length > 0) return undefined
    return managedVenueIds === undefined
      ? 'Nessun locale in questa organizzazione.'
      : 'Non gestisci nessun locale di questa organizzazione.'
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const formError = tournamentVenuesError(venueIds) ?? tournamentLimitsError({
      formatType,
      minParticipants,
      maxParticipants,
      startsAt,
      registrationClosesAt,
    })
    if (formError) {
      setError(formError)
      return
    }
    setError(undefined)
    setSubmitting(true)
    const starts = fromDateTimeInput(startsAt)
    const closes = fromDateTimeInput(registrationClosesAt)
    const request: TournamentCreateRequest = {
      organizationId: organizationId.trim(),
      venueIds,
      gameTypeId,
      name: name.trim(),
      ...(description.trim() ? { description: description.trim() } : {}),
      minParticipants: Number(minParticipants),
      ...(maxParticipants ? { maxParticipants: Number(maxParticipants) } : {}),
      ...(starts ? { startsAt: starts } : {}),
      ...(closes ? { registrationClosesAt: closes } : {}),
      format: formatType === 'ROUND_ROBIN'
        ? { type: 'ROUND_ROBIN', legs: Number(roundRobinLegs) }
        : { type: 'SINGLE_ELIMINATION', seeding, thirdPlaceMatch },
    }
    try {
      const tournament = await tournaments.createTournament(request, idempotencyKey)
      onCreated(tournament.id)
    } catch (reason: unknown) {
      setError(reason instanceof Error ? reason.message : 'Impossibile creare il torneo')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Card elevated>
      <form className="max-w-2xl space-y-4" onSubmit={(event) => void submit(event)}>
        <h2 className="text-lg font-semibold">Nuovo torneo</h2>
        <Input
          label="ID organizzazione"
          value={organizationId}
          onChange={(event) => setOrganizationOverride(event.target.value)}
          required
        />
        {gameTypesQuery.isError || venuesQuery.isError ? (
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            Impossibile caricare giochi o locali.
          </p>
        ) : (
          <>
            <label className="cg-field">
              <span className="cg-field-label">Tipologia di gioco</span>
              <select
                className="cg-input w-full"
                value={gameTypeId}
                onChange={(event) => setGameTypeId(event.target.value)}
                required
                disabled={gameTypesQuery.isPending}
              >
                <option value="">Seleziona un gioco</option>
                {gameTypesQuery.data?.map((gameType) => (
                  <option key={gameType.id} value={gameType.id}>{gameType.name}</option>
                ))}
              </select>
            </label>
            <TournamentVenuePicker
              venues={selectableVenues}
              value={venueIds}
              message={venuesMessage()}
              onChange={setVenueSelection}
            />
          </>
        )}
        <Input
          label="Nome torneo"
          value={name}
          onChange={(event) => setName(event.target.value)}
          maxLength={120}
          required
        />
        <Input
          label="Descrizione (opzionale)"
          value={description}
          onChange={(event) => setDescription(event.target.value)}
          maxLength={2000}
        />
        <label className="cg-field">
          <span className="cg-field-label">Formato</span>
          <select
            className="cg-input w-full"
            value={formatType}
            onChange={(event) => setFormatType(
              event.target.value === 'ROUND_ROBIN' ? 'ROUND_ROBIN' : 'SINGLE_ELIMINATION',
            )}
          >
            <option value="SINGLE_ELIMINATION">Eliminazione singola</option>
            <option value="ROUND_ROBIN">Girone all’italiana</option>
          </select>
        </label>
        {formatType === 'ROUND_ROBIN' && (
          <label className="cg-field">
            <span className="cg-field-label">Incontri per coppia</span>
            <select
              className="cg-input w-full"
              value={roundRobinLegs}
              onChange={(event) => setRoundRobinLegs(event.target.value)}
            >
              <option value="1">Una volta</option>
              <option value="2">Andata e ritorno</option>
            </select>
          </label>
        )}
        {formatType === 'SINGLE_ELIMINATION' && (
          <>
            <label className="cg-field">
              <span className="cg-field-label">Tabellone</span>
              <select
                className="cg-input w-full"
                value={seeding}
                onChange={(event) => setSeeding(event.target.value === 'MANUAL' ? 'MANUAL' : 'RANDOM')}
              >
                <option value="RANDOM">Sorteggio all’avvio</option>
                <option value="MANUAL">Teste di serie scelte a mano</option>
              </select>
            </label>
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={thirdPlaceMatch}
                onChange={(event) => setThirdPlaceMatch(event.target.checked)}
              />
              <span>Finale per il terzo posto</span>
            </label>
          </>
        )}
        <div className="grid gap-3 sm:grid-cols-2">
          <Input
            label="Partecipanti minimi"
            type="number"
            min={2}
            max={formatType === 'ROUND_ROBIN' ? 32 : 128}
            value={minParticipants}
            onChange={(event) => setMinParticipants(event.target.value)}
            required
          />
          <Input
            label="Partecipanti massimi (opzionale)"
            type="number"
            min={2}
            max={formatType === 'ROUND_ROBIN' ? 32 : 128}
            value={maxParticipants}
            onChange={(event) => setMaxParticipants(event.target.value)}
          />
          <Input
            label="Inizio previsto (opzionale)"
            type="datetime-local"
            value={startsAt}
            onChange={(event) => setStartsAt(event.target.value)}
          />
          <Input
            label="Chiusura iscrizioni (opzionale)"
            type="datetime-local"
            value={registrationClosesAt}
            onChange={(event) => setRegistrationClosesAt(event.target.value)}
          />
        </div>
        {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
        <div className="flex gap-2">
          <Button type="submit" disabled={submitting || gameTypesQuery.isPending || venuesQuery.isLoading}>
            {submitting ? 'Creazione…' : 'Crea bozza'}
          </Button>
          <Button type="button" variant="secondary" onClick={onCancel}>Annulla</Button>
        </div>
      </form>
    </Card>
  )
}
