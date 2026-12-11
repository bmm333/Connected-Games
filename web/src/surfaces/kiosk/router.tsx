import { HashRouter, Routes, Route } from 'react-router'
import { AttractView } from './views/AttractView'
import { QueueView } from './views/QueueView'
import { LeaderboardView } from './views/LeaderboardView'
import { KioskQrPage } from './pages/QrPage/QrPage'
import { LiveDisplayView } from './views/LiveDisplayView'
import { AppShell } from '@ui'
import type { MatchSseClient } from '@domain/simulator'
import type { MatchEventPublisher } from '@domain/simulator/MatchEvent'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import { TournamentsStandingsView } from './views/TournamentsStandingsView'

/**
 * Dedicated, lightweight router for the Kiosk/Totem surface.
 */
export function KioskRouter({
  matches,
  stats,
  tournaments,
  matchEvents,
}: {
  matches: MatchSseClient
  stats: StatsRepository
  tournaments: TournamentRepository
  matchEvents: MatchEventPublisher
}) {
  return (
    <HashRouter>
      <AppShell surface="kiosk" title="Arena display" subtitle="Stato del locale e partite in tempo reale">
        <Routes>
          <Route path="/" element={<KioskQrPage />} />
          <Route path="/attract" element={<AttractView />} />
          <Route path="/queue" element={<QueueView />} />
          <Route path="/leaderboard" element={<LeaderboardView stats={stats} />} />
          <Route
            path="/tournaments"
            element={
              <TournamentsStandingsView
                tournaments={tournaments}
                matchEvents={matchEvents}
              />
            }
          />
          <Route path="/live" element={<LiveDisplayView matches={matches} />} />
          <Route path="/final" element={<LiveDisplayView matches={matches} />} />
          <Route path="/offline" element={<LiveDisplayView matches={matches} />} />
        </Routes>
      </AppShell>
    </HashRouter>
  )
}
