import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { observeGoals, type Match, type MatchStreamStatus, type ObservedGoals } from '@domain/simulator'
import { MatchEventFeed } from '@match/ui/MatchEventFeed'
import { MatchScoreboard } from '@match/ui/MatchScoreboard'
import { useGameRules } from '@surfaces/shared/useGameRules'
import { useMatchGoals } from '@surfaces/shared/useMatchGoals'
import { Badge, Card, PageHeader } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

const STREAM_LABELS: Record<Exclude<MatchStreamStatus, 'connected'>, string> = {
  connecting: 'Connessione…',
  retrying: 'Riconnessione…',
  disconnected: 'Non collegato',
  error: 'Diretta non disponibile',
}

export function MatchView() {
  const { id = '' } = useParams()
  const [match, setMatch] = useState<Match | undefined>(undefined)
  const [observed, setObserved] = useState<ObservedGoals | undefined>(undefined)
  const [loading, setLoading] = useState(Boolean(id))
  const [error, setError] = useState<string | undefined>(undefined)
  const [streamStatus, setStreamStatus] = useState<MatchStreamStatus>(id ? 'connecting' : 'disconnected')
  const isFinal = match?.status === 'COMPLETED' || match?.status === 'CANCELLED'
  const matchDetailQuery = useQuery({
    queryKey: ['match', 'detail', match?.id],
    queryFn: async () => (await dependencies.matches.getMatch(match!.id)) ?? null,
    enabled: Boolean(match?.id && isFinal),
  })
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'tables', match?.venueId],
    queryFn: () => dependencies.catalog.listTables(match!.venueId),
    enabled: Boolean(match?.venueId),
  })

  useEffect(() => {
    if (!id) return
    let cancelled = false
    let streamUpdated = false

    const showMatch = (nextMatch: Match) => {
      const seenAt = new Date().toISOString()
      setMatch(nextMatch)
      setObserved((current) => observeGoals(current, nextMatch, seenAt))
      setLoading(false)
      setError(undefined)
    }

    const unsubscribe = dependencies.matches.subscribe(
      id,
      (nextMatch) => {
        streamUpdated = true
        if (!cancelled) showMatch(nextMatch)
      },
      (status) => {
        if (!cancelled) setStreamStatus(status)
      },
    )

    void dependencies.matches.getCurrentMatch(id)
      .then((currentMatch) => {
        if (cancelled) return
        if (!streamUpdated && currentMatch) showMatch(currentMatch)
        setLoading(false)
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setLoading(false)
          setError(reason instanceof Error ? reason.message : 'Impossibile caricare la partita')
        }
      })

    return () => {
      cancelled = true
      unsubscribe()
    }
  }, [id])

  const renderedMatch = isFinal && matchDetailQuery.data ? matchDetailQuery.data : match
  const feed = useMatchGoals(dependencies.matches, renderedMatch, observed)
  const tableName = tablesQuery.data?.find((table) => table.id === id)?.name
  const rulesOf = useGameRules(dependencies.catalog)
  const rules = { ...rulesOf(renderedMatch?.gameTypeId), resultOnly: renderedMatch?.pointsToWin === 1 }

  return (
    <div className="cg-mobile-page space-y-6">
      <PageHeader
        back={{ to: '/lobby', label: 'Torna alla lobby' }}
        title={tableName ?? 'Partita'}
        description={renderedMatch && !rules.resultOnly ? `Si vince a ${renderedMatch.pointsToWin} punti` : undefined}
        actions={renderedMatch && (
          <Badge tone={isFinal ? 'neutral' : streamStatus === 'connected' ? 'success' : 'warning'}>
            {isFinal
              ? renderedMatch.status === 'CANCELLED' ? 'Annullata' : 'Conclusa'
              : streamStatus === 'connected' ? 'In corso' : STREAM_LABELS[streamStatus]}
          </Badge>
        )}
      />

      {loading ? (
        <Card elevated><p role="status" className="text-[var(--cg-color-label-secondary)]">Caricamento partita…</p></Card>
      ) : error && !renderedMatch ? (
        <Card elevated><p role="alert" className="text-[var(--cg-color-status-warning)]">{error}</p></Card>
      ) : !renderedMatch ? (
        <Card elevated className="space-y-4">
          <p>Nessuna partita attiva su questo tavolo. Appena ne inizia una, la vedi qui.</p>
          <Link to="/lobby" className="cg-button cg-button-secondary">Scegli un altro tavolo</Link>
        </Card>
      ) : (
        <>
          <MatchScoreboard match={renderedMatch} />
          {!rules.resultOnly && <section aria-labelledby="match-feed-title">
            <h2 id="match-feed-title" className="mb-1 text-lg font-bold">Cronaca</h2>
            <MatchEventFeed
              match={renderedMatch}
              goals={feed.goals}
              missing={feed.isPending ? 0 : feed.missing}
              point={rules.point}
            />
          </section>}
        </>
      )}

      {feed.isError && !rules.resultOnly && (
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
          Impossibile caricare i {rules.point.many} precedenti della partita.
        </p>
      )}
      {matchDetailQuery.isError && (
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
          Impossibile caricare il dettaglio aggiornato della partita.
        </p>
      )}
    </div>
  )
}
