import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, Card, Input } from '@ui'
import { createUuidV7 } from '@domain/simulator'
import type { TournamentCreateRequest, TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'

export function TournamentCreateForm({
  tournaments,
  catalog,
  organizationId: initialOrganizationId,
  onCreated,
  onCancel,
}: {
  tournaments: TournamentRepository
  catalog: SimulatorCatalogRepository
  organizationId?: string
  onCreated(tournamentId: string): void
  onCancel(): void
}) {
  const [idempotencyKey] = useState(() => createUuidV7())
  const [organizationOverride, setOrganizationOverride] = useState<string>()
  const organizationId = organizationOverride ?? initialOrganizationId ?? ''
  const [formatType, setFormatType] = useState<'SINGLE_ELIMINATION' | 'ROUND_ROBIN'>(
    'SINGLE_ELIMINATION',
  )
  const [roundRobinLegs, setRoundRobinLegs] = useState('1')
  const [venueId, setVenueId] = useState('')
  const [gameTypeId, setGameTypeId] = useState('')
  const [name, setName] = useState('')
  const [minParticipants, setMinParticipants] = useState('2')
  const [error, setError] = useState<string>()
  const [submitting, setSubmitting] = useState(false)
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: () => catalog.listGameTypes(),
  })
  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues'],
    queryFn: () => catalog.listVenues(),
  })

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(undefined)
    setSubmitting(true)
    const request: TournamentCreateRequest = {
      organizationId: organizationId.trim(),
      ...(venueId ? { venueId } : {}),
      gameTypeId,
      name: name.trim(),
      minParticipants: Number(minParticipants),
      format: formatType === 'ROUND_ROBIN'
        ? { type: 'ROUND_ROBIN', legs: Number(roundRobinLegs) }
        : {
          type: 'SINGLE_ELIMINATION',
          seeding: 'RANDOM',
          thirdPlaceMatch: false,
        },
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
      <form className="space-y-4" onSubmit={(event) => void submit(event)}>
        <h2 className="text-lg font-semibold">Crea torneo</h2>
        <Input
          label="Organization ID"
          value={organizationId}
          onChange={(event) => setOrganizationOverride(event.target.value)}
          required
        />
        {gameTypesQuery.isError || venuesQuery.isError ? (
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            Impossibile caricare giochi o locali da Catalog.
          </p>
        ) : (
          <>
            <label className="block space-y-2 text-sm">
              <span>Tipologia di gioco</span>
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
            <label className="block space-y-2 text-sm">
              <span>Locale (opzionale)</span>
              <select
                className="cg-input w-full"
                value={venueId}
                onChange={(event) => setVenueId(event.target.value)}
                disabled={venuesQuery.isPending}
              >
                <option value="">Qualsiasi locale dell’organizzazione</option>
                {venuesQuery.data?.map((venue) => (
                  <option key={venue.id} value={venue.id}>{venue.name}</option>
                ))}
              </select>
            </label>
          </>
        )}
        <Input
          label="Nome torneo"
          value={name}
          onChange={(event) => setName(event.target.value)}
          maxLength={120}
          required
        />
        <label className="block space-y-2 text-sm">
          <span>Formato</span>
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
          <label className="block space-y-2 text-sm">
            <span>Incontri per coppia</span>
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
        <Input
          label="Partecipanti minimi"
          type="number"
          min={2}
          max={formatType === 'ROUND_ROBIN' ? 32 : 128}
          value={minParticipants}
          onChange={(event) => setMinParticipants(event.target.value)}
          required
        />
        <p className="text-xs text-[var(--cg-color-label-secondary)]">
          Il servizio supporta eliminazione singola e girone all’italiana fino a 32 partecipanti.
          Per il Round Robin, anche i partecipanti minimi non possono superare 32.
        </p>
        {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
        <div className="flex gap-2">
          <Button type="submit" disabled={submitting || gameTypesQuery.isPending || venuesQuery.isPending}>
            {submitting ? 'Creazione…' : 'Crea bozza'}
          </Button>
          <Button type="button" variant="secondary" onClick={onCancel}>Annulla</Button>
        </div>
      </form>
    </Card>
  )
}
