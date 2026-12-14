import { useNetworkStatus } from '@shared/offline/useNetworkStatus'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Badge, Button, Card } from '@ui'
import { Link, useNavigate } from 'react-router'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

export function ProfileView() {
  const isOnline = useNetworkStatus()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [logoutError, setLogoutError] = useState<string>()
  const [loggingOut, setLoggingOut] = useState(false)

  const sessionQuery = useQuery({
    queryKey: ['auth', 'session'],
    queryFn: async () => (await dependencies.auth.getStoredSession()) ?? null,
  })

  const session = sessionQuery.data
  const participantId = session?.playerId
  const currentUserQuery = useQuery({
    queryKey: ['auth', 'current-user'],
    queryFn: () => dependencies.auth.getCurrentUser(),
    enabled: session?.kind === 'user',
  })

  const statsQuery = useQuery({
    queryKey: ['stats', 'participant', participantId],
    queryFn: async () =>
      (await dependencies.stats.getParticipantSummary(participantId!)) ?? null,
    enabled: Boolean(participantId),
  })

  async function handleLogout() {
    setLogoutError(undefined)
    setLoggingOut(true)
    try {
      await dependencies.auth.logout()
      queryClient.clear()
      navigate('/login', { replace: true })
    } catch (reason: unknown) {
      setLogoutError(reason instanceof Error ? reason.message : 'Impossibile terminare la sessione')
    } finally {
      setLoggingOut(false)
    }
  }

  return (
    <div className="cg-mobile-page space-y-6">
      <div className="flex items-center justify-between gap-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-[var(--cg-color-accent-label)]">
            Account
          </p>
          <h1 className="mt-1 text-2xl font-bold">Profilo</h1>
        </div>
        <Link to="/lobby" className="cg-button cg-button-secondary">
          Torna alla lobby
        </Link>
      </div>

      <Card elevated className="space-y-5">
        {sessionQuery.isPending ? (
          <p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento profilo…</p>
        ) : sessionQuery.isError ? (
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            Impossibile caricare la sessione del profilo.
          </p>
        ) : !session ? (
          <div className="space-y-3">
            <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna sessione attiva.</p>
            <Link to="/" className="cg-button cg-button-primary inline-block">Crea sessione guest</Link>
          </div>
        ) : (
          <>
            <div className="flex items-center gap-4">
              <div className="flex h-14 w-14 items-center justify-center rounded-full border border-purple-500/40 bg-purple-600/20 text-xl font-bold text-purple-300">
                {session.kind.slice(0, 2).toUpperCase()}
              </div>
              <div>
                <h2 className="text-lg font-semibold">
                  {currentUserQuery.data?.displayName ?? session.displayName ?? `Sessione ${session.kind}`}
                </h2>
                <p className="text-xs text-neutral-400">ID: {session.id}</p>
                {currentUserQuery.data?.email && (
                  <p className="text-xs text-neutral-400">{currentUserQuery.data.email}</p>
                )}
              </div>
            </div>
            {currentUserQuery.isError && (
              <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                Impossibile aggiornare i dati del profilo.
              </p>
            )}

            <div className="grid grid-cols-2 gap-4 border-t border-neutral-800 pt-4 text-sm">
              <div>
                <span className="mb-2 block text-xs text-neutral-400">Stato rete</span>
                <Badge tone={isOnline ? 'success' : 'warning'}>
                  {isOnline ? 'Online' : 'Offline'}
                </Badge>
              </div>
              <div>
                <span className="mb-2 block text-xs text-neutral-400">Partite giocate</span>
                <span className="font-semibold text-neutral-200">
                  {!participantId
                    ? '—'
                    : statsQuery.isPending ? '…' : statsQuery.isError ? '—' : (statsQuery.data?.matches ?? 0)}
                </span>
              </div>
            </div>
            {statsQuery.isError && (
              <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                Impossibile caricare le statistiche del profilo.
              </p>
            )}
            {logoutError && (
              <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{logoutError}</p>
            )}
            <Button type="button" variant="secondary" disabled={loggingOut} onClick={() => void handleLogout()}>
              {loggingOut ? 'Uscita…' : 'Esci'}
            </Button>
          </>
        )}
      </Card>
    </div>
  )
}
