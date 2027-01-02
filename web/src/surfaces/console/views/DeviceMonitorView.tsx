import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Table } from '@domain/catalog/TableLookup'
import type { UserSession } from '@domain/console/auth/UserSession'
import type { DeviceSurface, PairedDevice } from '@domain/monitoring/DeviceRepository'
import type { HubState, TableActivity } from '@domain/monitoring/MonitoringRepository'
import { formatDateTime, formatElapsed, formatTimeAgo } from '@shared/lib/formatTime'
import { Badge, Button, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

const REFRESH_MILLISECONDS = 30_000

const SURFACE_LABELS: Record<DeviceSurface, string> = {
  KIOSK: 'Schermo del tavolo',
}

const secondaryText = 'text-sm text-[var(--cg-color-label-secondary)]'
const warningText = 'text-sm text-[var(--cg-color-status-warning)]'

export function DeviceMonitorView() {
  const { consoleAuth } = useConsoleDependencies()
  const sessionQuery = useQuery({
    queryKey: ['console-auth', 'session'],
    queryFn: async () => (await consoleAuth.getCurrentSession()) ?? null,
  })
  const session = sessionQuery.data
  const admin = session?.role === 'platform_admin'
  const canWrite = session?.permissions.includes('devices:write') ?? false
  const venueIds = session ? managedVenueIds(session) : []

  return (
    <AdminSectionShell
      title="Dispositivi"
      description={admin
        ? 'Gli hub di tutti i locali, prima quelli offline. Si aggiornano ogni 30 secondi.'
        : 'Hub, tavoli e schermi del locale. Hub e tavoli si aggiornano ogni 30 secondi.'}
      actions={canWrite && (
        <Link to="/devices/add" className="cg-button cg-button-primary">Genera codice di associazione</Link>
      )}
    >
      {sessionQuery.isPending ? (
        <Card elevated><p role="status" className={secondaryText}>Caricamento…</p></Card>
      ) : !session ? (
        <Card elevated><p role="alert" className={warningText}>Impossibile caricare il profilo.</p></Card>
      ) : admin ? (
        <PlatformHubs canUnpair={canWrite} />
      ) : venueIds.length === 0 ? (
        <Card elevated>
          <p className={secondaryText}>Nessun locale da monitorare: qui compaiono i dispositivi dei locali che gestisci.</p>
        </Card>
      ) : (
        <ManagedVenues venueIds={venueIds} canUnpair={canWrite} />
      )}
    </AdminSectionShell>
  )
}

function managedVenueIds(session: UserSession): readonly string[] {
  if (session.user.venueIds?.length) return session.user.venueIds
  return session.user.venueId ? [session.user.venueId] : []
}

function useNow(): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), REFRESH_MILLISECONDS)
    return () => window.clearInterval(timer)
  }, [])
  return now
}

function ManagedVenues({ venueIds, canUnpair }: { venueIds: readonly string[]; canUnpair: boolean }) {
  const { catalog } = useConsoleDependencies()
  const [selectedVenueId, setSelectedVenueId] = useState('')
  const venueId = venueIds.includes(selectedVenueId) ? selectedVenueId : venueIds[0]
  const venueQueries = useQueries({
    queries: venueIds.map((id) => ({
      queryKey: ['catalog', 'venue', id],
      queryFn: () => catalog.getVenue(id),
    })),
  })
  const venueName = (id: string) => venueQueries[venueIds.indexOf(id)]?.data?.name ?? id

  return (
    <>
      {venueIds.length > 1 && (
        <label className="block max-w-md space-y-2 text-sm">
          <span className="font-medium">Locale</span>
          <select
            className="cg-input w-full"
            value={venueId}
            onChange={(event) => setSelectedVenueId(event.target.value)}
            aria-label="Seleziona locale"
          >
            {venueIds.map((id) => (
              <option key={id} value={id}>{venueName(id)}</option>
            ))}
          </select>
        </label>
      )}
      <VenueMonitor key={venueId} venueId={venueId} venueName={venueName(venueId)} canUnpair={canUnpair} />
    </>
  )
}

function PlatformHubs({ canUnpair }: { canUnpair: boolean }) {
  const { catalog, monitoring } = useConsoleDependencies()
  const now = useNow()
  const [selectedVenueId, setSelectedVenueId] = useState('')
  const hubsQuery = useQuery({
    queryKey: ['monitoring', 'hubs'],
    queryFn: () => monitoring.listHubs(),
    refetchInterval: REFRESH_MILLISECONDS,
  })
  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues'],
    queryFn: () => catalog.listVenues(),
  })
  const venueName = (venueId: string) =>
    venuesQuery.data?.find((venue) => venue.id === venueId)?.name ?? venueId
  const hubs = [...(hubsQuery.data ?? [])].sort((left, right) =>
    Number(left.online) - Number(right.online) ||
    venueName(left.venueId).localeCompare(venueName(right.venueId), 'it'),
  )
  const activeVenueId = hubs.some((hub) => hub.venueId === selectedVenueId)
    ? selectedVenueId
    : hubs[0]?.venueId
  const offline = hubs.filter((hub) => !hub.online).length

  if (hubsQuery.isPending) {
    return <Card elevated><p role="status" className={secondaryText}>Caricamento hub…</p></Card>
  }
  if (hubsQuery.isError && hubsQuery.data === undefined) {
    return (
      <Card elevated className="space-y-3">
        <p role="alert" className={warningText}>Impossibile caricare gli hub.</p>
        <Button type="button" variant="secondary" onClick={() => void hubsQuery.refetch()}>Riprova</Button>
      </Card>
    )
  }
  if (activeVenueId === undefined) {
    return <Card elevated><p className={secondaryText}>Nessun hub si è ancora collegato al cloud.</p></Card>
  }

  return (
    <div className="grid gap-6 lg:grid-cols-[minmax(16rem,0.8fr)_minmax(0,1.5fr)]">
      <Card elevated className="space-y-3">
        <h2 className="text-lg font-semibold">Hub della piattaforma</h2>
        <p className={secondaryText}>{hubs.length === 1 ? '1 hub' : `${hubs.length} hub`} · {offline} offline</p>
        {hubsQuery.isError && <StaleDataAlert />}
        <ul aria-label="Hub della piattaforma">
          {hubs.map((hub) => (
            <li key={hub.venueId}>
              <button
                type="button"
                aria-pressed={activeVenueId === hub.venueId}
                onClick={() => setSelectedVenueId(hub.venueId)}
                className={`cg-list-choice ${activeVenueId === hub.venueId ? 'is-active' : ''}`}
              >
                <span className="flex flex-wrap items-baseline justify-between gap-2">
                  <span className="font-semibold">{venueName(hub.venueId)}</span>
                  <HubPresence hub={hub} now={now} />
                </span>
                <span className={`mt-1 block ${secondaryText}`}>{hubSummary(hub, now)}</span>
              </button>
            </li>
          ))}
        </ul>
      </Card>
      <VenueMonitor
        key={activeVenueId}
        venueId={activeVenueId}
        venueName={venueName(activeVenueId)}
        canUnpair={canUnpair}
      />
    </div>
  )
}

function hubSummary(hub: HubState, now: number): string {
  return [
    hub.lastStatusAt ? `Ultimo stato ${formatTimeAgo(hub.lastStatusAt, now)}` : 'Nessuno stato ricevuto',
    ...(hub.pendingEvents ? [hub.pendingEvents === 1 ? '1 evento da inviare' : `${hub.pendingEvents} eventi da inviare`] : []),
    ...(hub.version ? [`versione ${hub.version}`] : []),
  ].join(' · ')
}

function VenueMonitor({
  venueId,
  venueName,
  canUnpair,
}: {
  venueId: string
  venueName: string
  canUnpair: boolean
}) {
  const { catalog, monitoring, devices } = useConsoleDependencies()
  const queryClient = useQueryClient()
  const now = useNow()
  const [notice, setNotice] = useState<{ readonly error: boolean; readonly text: string }>()
  const hubQuery = useQuery({
    queryKey: ['monitoring', 'venue', venueId, 'hub'],
    queryFn: async () => (await monitoring.getVenueHub(venueId)) ?? null,
    refetchInterval: REFRESH_MILLISECONDS,
  })
  const activityQuery = useQuery({
    queryKey: ['monitoring', 'venue', venueId, 'tables-activity'],
    queryFn: () => monitoring.listTablesActivity(venueId),
    refetchInterval: REFRESH_MILLISECONDS,
  })
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'venue', venueId, 'tables'],
    queryFn: () => catalog.listTables(venueId),
  })
  const devicesQuery = useQuery({
    queryKey: ['devices', 'venue', venueId],
    queryFn: () => devices.listVenueDevices(venueId),
  })
  const unpairMutation = useMutation({
    mutationFn: (deviceId: string) => devices.unpairDevice(deviceId),
    onSuccess: async () => {
      setNotice({ error: false, text: 'Schermo scollegato.' })
      await queryClient.invalidateQueries({ queryKey: ['devices', 'venue', venueId] })
    },
    onError: () => setNotice({ error: true, text: 'Impossibile scollegare lo schermo. Riprova.' }),
  })
  const tableName = (tableId: string) =>
    tablesQuery.data?.find((table) => table.id === tableId)?.name ?? tableId

  function unpair(device: PairedDevice) {
    const confirmed = window.confirm(
      `Scollegare lo schermo di ${tableName(device.tableId)}? Smette di funzionare entro 15 minuti; per usarlo di nuovo serve un nuovo codice di associazione.`,
    )
    if (!confirmed) return
    setNotice(undefined)
    unpairMutation.mutate(device.id)
  }

  return (
    <section aria-label={`Dispositivi di ${venueName}`} className="space-y-6">
      <h2 className="text-xl font-semibold">{venueName}</h2>

      <Card elevated className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="text-lg font-semibold">Hub</h3>
          {hubQuery.data && <HubPresence hub={hubQuery.data} now={now} />}
        </div>
        {hubQuery.isPending ? (
          <p role="status" className={secondaryText}>Caricamento stato dell’hub…</p>
        ) : hubQuery.data === undefined ? (
          <p role="alert" className={warningText}>Impossibile caricare lo stato dell’hub.</p>
        ) : hubQuery.data === null ? (
          <p className={secondaryText}>Hub mai collegato: il suo stato compare qui quando si collega al cloud.</p>
        ) : (
          <>
            {hubQuery.isError && <StaleDataAlert />}
            <HubFigures hub={hubQuery.data} now={now} />
          </>
        )}
      </Card>

      <Card elevated className="space-y-3">
        <h3 className="text-lg font-semibold">Tavoli</h3>
        {activityQuery.isPending || tablesQuery.isPending ? (
          <p role="status" className={secondaryText}>Caricamento tavoli…</p>
        ) : activityQuery.data === undefined ? (
          <p role="alert" className={warningText}>Impossibile caricare l’attività dei tavoli.</p>
        ) : (
          <>
            {activityQuery.isError && <StaleDataAlert />}
            {tablesQuery.isError && (
              <p role="alert" className={warningText}>Nomi dei tavoli non disponibili.</p>
            )}
            <TableActivityList
              rows={tableRows(tablesQuery.data ?? [], activityQuery.data)}
              now={now}
            />
          </>
        )}
      </Card>

      <Card elevated className="space-y-3">
        <h3 className="text-lg font-semibold">Schermi associati</h3>
        {notice && (
          <p role={notice.error ? 'alert' : 'status'} className={notice.error ? warningText : 'text-sm text-[var(--cg-color-status-success)]'}>
            {notice.text}
          </p>
        )}
        {devicesQuery.isPending ? (
          <p role="status" className={secondaryText}>Caricamento schermi…</p>
        ) : devicesQuery.isError ? (
          <div className="space-y-3">
            <p role="alert" className={warningText}>Impossibile caricare gli schermi del locale.</p>
            <Button type="button" variant="secondary" onClick={() => void devicesQuery.refetch()}>Riprova</Button>
          </div>
        ) : devicesQuery.data.length === 0 ? (
          <p className={secondaryText}>Nessuno schermo associato ai tavoli di questo locale.</p>
        ) : (
          <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
            {devicesQuery.data.map((device) => (
              <li key={device.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                <span>
                  <span className="block font-medium">{tableName(device.tableId)}</span>
                  <span className="block text-[var(--cg-color-label-secondary)]">
                    {SURFACE_LABELS[device.surface]} · associato il {formatDateTime(device.pairedAt)}
                  </span>
                  <span className="block text-[var(--cg-color-label-secondary)]">
                    Ultimo contatto <TimeAgo time={device.lastSeenAt} now={now} />
                  </span>
                </span>
                {canUnpair && (
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={unpairMutation.isPending}
                    aria-label={`Scollega lo schermo di ${tableName(device.tableId)}`}
                    onClick={() => unpair(device)}
                  >
                    Scollega
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
      </Card>
    </section>
  )
}

function HubPresence({ hub, now }: { hub: HubState; now: number }) {
  return (
    <span className="inline-flex flex-wrap items-baseline gap-2 text-sm">
      <Badge tone={hub.online ? 'success' : 'warning'}>{hub.online ? 'Online' : 'Offline'}</Badge>
      <span className="text-[var(--cg-color-label-secondary)]">
        da <time dateTime={hub.since} title={formatDateTime(hub.since)}>{formatElapsed(hub.since, now)}</time>
      </span>
    </span>
  )
}

function HubFigures({ hub, now }: { hub: HubState; now: number }) {
  return (
    <div className="cg-metrics">
      <AdminMetric
        label="Ultimo stato"
        value={hub.lastStatusAt ? formatTimeAgo(hub.lastStatusAt, now) : 'Mai ricevuto'}
        detail={hub.lastStatusAt ? formatDateTime(hub.lastStatusAt) : 'L’hub manda il suo stato ogni minuto.'}
      />
      <AdminMetric label="Versione" value={hub.version ?? '—'} />
      <AdminMetric
        label="Eventi da inviare"
        value={hub.pendingEvents === undefined ? '—' : String(hub.pendingEvents)}
        detail={hub.pendingEvents ? 'Salvati sull’hub, il cloud non li ha ancora confermati.' : undefined}
      />
      <AdminMetric
        label="Broker del locale"
        value={hub.localBroker === undefined ? '—' : hub.localBroker ? 'Collegato' : 'Non collegato'}
      />
    </div>
  )
}

interface TableRow {
  readonly id: string
  readonly name: string
  readonly activity?: TableActivity
}

function tableRows(tables: readonly Table[], activity: readonly TableActivity[]): readonly TableRow[] {
  const active = new Set(activity.map((item) => item.tableId))
  return [
    ...activity.map((item) => ({
      id: item.tableId,
      name: tables.find((table) => table.id === item.tableId)?.name ?? item.tableId,
      activity: item,
    })),
    ...tables
      .filter((table) => !active.has(table.id))
      .map((table) => ({ id: table.id, name: table.name })),
  ]
}

function TableActivityList({ rows, now }: { rows: readonly TableRow[]; now: number }) {
  if (rows.length === 0) {
    return <p className={secondaryText}>Nessun tavolo installato in questo locale.</p>
  }
  return (
    <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
      {rows.map((row) => (
        <li key={row.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
          <span>
            <span className="block font-medium">{row.name}</span>
            <span className="block text-[var(--cg-color-label-secondary)]">
              {row.activity ? (
                <>Ultimo evento <TimeAgo time={row.activity.lastEventAt} now={now} /></>
              ) : 'Nessun evento ricevuto'}
            </span>
          </span>
          {row.activity?.currentMatchId ? (
            <Link
              to="/live"
              aria-label={`Partita in corso su ${row.name}`}
              className="font-semibold text-[var(--cg-color-accent-label)] underline-offset-4 hover:underline"
            >
              Partita in corso
            </Link>
          ) : (
            <Badge tone="success">Libero</Badge>
          )}
        </li>
      ))}
    </ul>
  )
}

function TimeAgo({ time, now }: { time: string; now: number }) {
  return <time dateTime={time} title={formatDateTime(time)}>{formatTimeAgo(time, now)}</time>
}

function StaleDataAlert() {
  return (
    <p role="alert" className={warningText}>
      Aggiornamento non riuscito: i dati potrebbero non essere aggiornati.
    </p>
  )
}
