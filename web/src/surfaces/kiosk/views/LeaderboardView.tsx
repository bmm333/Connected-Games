import { useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import { Card, PageHeader } from '@ui'

export function LeaderboardView({ stats }: { stats: StatsRepository }) {
  const [searchParams] = useSearchParams()
  const venueId = searchParams.get('venueId') ?? undefined

  const leaderboardQuery = useQuery({
    queryKey: ['stats', 'leaderboard', venueId],
    queryFn: () => stats.getLeaderboard({ venueId, limit: 20 }),
  })

  return (
    <div className="max-w-3xl space-y-8">
      <PageHeader title="Classifica" />

      <Card elevated className="overflow-hidden">
        {leaderboardQuery.isPending ? (
          <p role="status" className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento classifica…</p>
        ) : leaderboardQuery.isError ? (
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare la classifica.</p>
        ) : leaderboardQuery.data.length === 0 ? (
          <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun risultato disponibile in classifica.</p>
        ) : (
          <table className="w-full text-left">
            <thead>
              <tr className="border-b border-[var(--cg-color-border-default)] text-sm text-[var(--cg-color-label-secondary)]">
                <th className="p-4">Pos</th>
                <th className="p-4">Giocatore</th>
                <th className="p-4 text-right">Vittorie</th>
                <th className="p-4 text-right">Punti</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--cg-color-border-subtle)]">
              {leaderboardQuery.data.map((entry) => (
                <tr key={entry.participantId}>
                  <td className="p-4 text-lg font-bold tabular-nums">{entry.rank}</td>
                  <td className="p-4 font-medium">{entry.displayName ?? entry.participantId}</td>
                  <td className="p-4 text-right tabular-nums">{entry.wins}</td>
                  <td className="p-4 text-right font-semibold tabular-nums">
                    {entry.pointsFor}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
    </div>
  )
}
