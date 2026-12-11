import { useQuery } from '@tanstack/react-query'
import { Button, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

export function UsersView() {
  const { consoleAuth } = useConsoleDependencies()
  const currentUserQuery = useQuery({
    queryKey: ['console-auth', 'current-user'],
    queryFn: async () => (await consoleAuth.getCurrentSession()) ?? null,
  })

  return (
    <AdminSectionShell
      title="Profilo utente"
      description="Consulta i dati del tuo account Identity."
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
              <dd>{currentUserQuery.data.role.replaceAll('_', ' ')}</dd>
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
            {currentUserQuery.data.user.venueId && (
              <div className="flex flex-wrap justify-between gap-2">
                <dt className="text-[var(--cg-color-label-secondary)]">Venue ID</dt>
                <dd>{currentUserQuery.data.user.venueId}</dd>
              </div>
            )}
          </dl>
        </Card>
      )}
    </AdminSectionShell>
  )
}
