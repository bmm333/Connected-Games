import { HashRouter, Routes, Route } from 'react-router'
import { AttractView } from './views/AttractView'
import { QueueView } from './views/QueueView'
import { LeaderboardView } from './views/LeaderboardView'
import { KioskQrPage } from './pages/QrPage/QrPage'
import { LiveDisplayView } from './views/LiveDisplayView'
import { StatisticsHistoryView } from './views/StatisticsHistoryView'
import { AppShell } from '@ui'
import type { MatchEventPublisher, MatchRestClient, MatchSseClient } from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { KeyValueStoreUseCases } from '@use-cases/storage/CreateKeyValueStoreUseCases'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { communicationConfig } from '@shared/communication/config'
import type { KioskDependencies } from './composition-root'
import { TournamentsStandingsView } from './views/TournamentsStandingsView'

/**
 * Dedicated, lightweight router for the Kiosk/Totem surface.
 */
export function KioskRouter({
  auth,
  catalog,
  venueId,
  matches,
  matchEvents,
  stats,
  tournaments,
  storage,
}: {
  auth: KioskDependencies['auth']
  catalog: SimulatorCatalogRepository
  venueId?: string
  matches: MatchRestClient & MatchSseClient
  matchEvents: MatchEventPublisher
  stats: StatsRepository
  tournaments: TournamentRepository
  storage: KeyValueStoreUseCases
}) {
  const live = (
    <LiveDisplayView
      matches={matches}
      catalog={catalog}
      venueId={venueId}
      playerUrl={communicationConfig.playerUrl}
    />
  )
  return (
    <HashRouter>
      <AppShell surface="kiosk" title="Arena display" subtitle="Stato del locale e partite in tempo reale">
        <Routes>
          <Route path="/" element={<KioskQrPage auth={auth} />} />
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
          <Route
            path="/statistics"
            element={
              <StatisticsHistoryView
                matchEvents={matchEvents}
                stats={stats}
                storage={storage}
              />
            }
          />
          <Route path="/live" element={live} />
          <Route path="/final" element={live} />
          <Route path="/offline" element={live} />
        </Routes>
      </AppShell>
    </HashRouter>
  )
}
