import { ROLE_LABELS } from '../roleLabels'
import { useQuery } from '@tanstack/react-query'
import { Button, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'
import type { Permission } from '@domain/console/auth/Role'

const PERMISSION_LABELS: Record<Permission, string> = {
  'overview:view': 'Vedere panoramica, statistiche e simulatore',
  'tables:read': 'Consultare tavoli, locali, tipi di gioco e partite live',
  'tables:write': 'Inviare comandi ai tavoli',
  'tournaments:write': 'Gestire i tornei',
  'devices:read': 'Consultare i dispositivi',
  'devices:write': 'Associare nuovi dispositivi',
}

export function UsersView() {
  const { consoleAuth } = useConsoleDependencies()
  const currentUserQuery = useQuery({
    queryKey: ['console-auth', 'current-user'],
    queryFn: async () => (await consoleAuth.getCurrentSession()) ?? null,
  })
  const user = currentUserQuery.data?.user
  const venueIds = user?.venueIds ?? (user?.venueId ? [user.venueId] : [])

  return (
    <AdminSectionShell
      title="Profilo"
    >
      {currentUserQuery.isPending ? (
        <Card elevated><p role="status">Caricamento profilo…</p></Card>
      ) : currentUserQuery.isError ? (
        <Card elevated className="space-y-3">
          <p role="alert">{currentUserQuery.error.message || 'Impossibile caricare il profilo.'}</p>
          <Button type="button" variant="secondary" onClick={() => void currentUserQuery.refetch()}>
            Riprova
          </Button>
        </Card>
      ) : currentUserQuery.data === null ? (
        <Card elevated><p role="status">Nessun profilo utente disponibile.</p></Card>
      ) : (
        <Card elevated>
          <h2 className="text-lg font-semibold">{currentUserQuery.data.user.name}</h2>
          <dl className="mt-3 space-y-2 text-sm">
            <div className="flex flex-wrap justify-between gap-2">
              <dt className="text-[var(--cg-color-label-secondary)]">Email</dt>
              <dd>{currentUserQuery.data.user.email}</dd>
            </div>
            <div className="flex flex-wrap justify-between gap-2">
              <dt className="text-[var(--cg-color-label-secondary)]">Ruolo Console</dt>
              <dd>{ROLE_LABELS[currentUserQuery.data.role] ?? currentUserQuery.data.role}</dd>
            </div>
            {currentUserQuery.data.user.playerId && (
              <div className="flex flex-wrap justify-between gap-2">
                <dt className="text-[var(--cg-color-label-secondary)]">Player ID</dt>
                <dd>{currentUserQuery.data.user.playerId}</dd>
              </div>
            )}
            {currentUserQuery.data.user.organizationId && (
              <div className="flex flex-wrap justify-between gap-2">
                <dt className="text-[var(--cg-color-label-secondary)]">Organization ID</dt>
                <dd>{currentUserQuery.data.user.organizationId}</dd>
              </div>
            )}
            {venueIds.length > 0 && (
              <div className="flex flex-wrap justify-between gap-2">
                <dt className="text-[var(--cg-color-label-secondary)]">
                  {venueIds.length === 1 ? 'Venue ID' : 'Venue ID gestiti'}
                </dt>
                <dd>
                  <ul aria-label="Locali gestiti" className="space-y-1 text-right">
                    {venueIds.map((venueId) => <li key={venueId}>{venueId}</li>)}
                  </ul>
                </dd>
              </div>
            )}
          </dl>
          <h3 className="mt-5 text-sm font-semibold">Cosa puoi fare in Console</h3>
          {currentUserQuery.data.permissions.length === 0 ? (
            <p className="mt-2 text-sm text-[var(--cg-color-label-secondary)]">
              Nessun permesso: chiedi a un amministratore di assegnarti un ruolo.
            </p>
          ) : (
            <ul aria-label="Permessi" className="mt-2 space-y-1 text-sm">
              {currentUserQuery.data.permissions.map((permission) => (
                <li key={permission}>{PERMISSION_LABELS[permission]}</li>
              ))}
            </ul>
          )}
        </Card>
      )}
    </AdminSectionShell>
  )
}
