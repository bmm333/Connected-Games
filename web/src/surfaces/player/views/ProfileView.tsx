import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Badge, Button, Card, PageHeader } from '@ui'
import { Link, useNavigate } from 'react-router'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

export function ProfileView() {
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
      <PageHeader title="Profilo" />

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
            <Link to="/" className="cg-button cg-button-primary inline-block">Crea sessione ospite</Link>
          </div>
        ) : (
          <>
            <div className="flex items-start justify-between gap-4">
              <div className="min-w-0">
                <h2 className="text-xl font-semibold">
                  {currentUserQuery.data?.displayName ?? session.displayName ?? 'Giocatore'}
                </h2>
                {currentUserQuery.data?.email && (
                  <p className="text-sm text-[var(--cg-color-label-secondary)]">{currentUserQuery.data.email}</p>
                )}
              </div>
              <Badge tone={session.kind === 'user' ? 'success' : 'neutral'}>
                {session.kind === 'user' ? 'Account' : 'Ospite'}
              </Badge>
            </div>
            {currentUserQuery.isError && (
              <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                Impossibile aggiornare i dati del profilo.
              </p>
            )}

            <p className="flex items-baseline justify-between gap-4 border-t border-[var(--cg-color-border-subtle)] pt-4">
              <span className="text-[var(--cg-color-label-secondary)]">Partite giocate</span>
              <span className="text-lg font-semibold">
                {!participantId
                  ? '—'
                  : statsQuery.isPending ? '…' : statsQuery.isError ? '—' : (statsQuery.data?.matches ?? 0)}
              </span>
            </p>
            {session.kind === 'guest' && (
              <div className="space-y-3 border-t border-[var(--cg-color-border-subtle)] pt-4">
                <p className="text-sm text-[var(--cg-color-label-secondary)]">
                  Da ospite ritrovi i risultati solo su questo dispositivo. Con un account li ritrovi ovunque.
                </p>
                <Link to="/guest/save" className="cg-button cg-button-primary">Salva il profilo</Link>
              </div>
            )}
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
