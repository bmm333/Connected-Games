import type { ReactNode } from 'react'
import { HashRouter, Navigate, Routes, Route, useLocation } from 'react-router'
import { AttractView } from './views/AttractView'
import { QueueView } from './views/QueueView'
import { LeaderboardView } from './views/LeaderboardView'
import { KioskQrPage } from './pages/QrPage/QrPage'
import { LiveDisplayView } from './views/LiveDisplayView'
import { StatisticsHistoryView } from './views/StatisticsHistoryView'
import { AppShell } from '@ui'
import type { MatchEventPublisher, MatchRestClient, MatchSseClient, TableLobbyClient } from '@domain/simulator'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { KeyValueStoreUseCases } from '@use-cases/storage/CreateKeyValueStoreUseCases'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { communicationConfig } from '@shared/communication/config'
import type { KioskDependencies } from './composition-root'
import { TournamentsStandingsView } from './views/TournamentsStandingsView'

/** The pages read the venue from the address: when it is missing there, it is the one of `config.json`. */
function VenueInAddress({ venueId, children }: { venueId?: string; children: ReactNode }) {
  const { pathname, search } = useLocation()
  const params = new URLSearchParams(search)
  if (!venueId || params.get('venueId')) return children
  params.set('venueId', venueId)
  return <Navigate to={{ pathname, search: params.toString() }} replace />
}

/**
 * Dedicated, lightweight router for the Kiosk/Totem surface.
 */
export function KioskRouter({
  auth,
  catalog,
  venueId,
  matches,
  lobbies,
  matchEvents,
  stats,
  tournaments,
  storage,
}: {
  auth: KioskDependencies['auth']
  catalog: SimulatorCatalogRepository
  venueId?: string
  matches: MatchRestClient & MatchSseClient
  lobbies?: TableLobbyClient
  matchEvents: MatchEventPublisher
  stats: StatsRepository
  tournaments: TournamentRepository
  storage: KeyValueStoreUseCases
}) {
  const live = (
    <LiveDisplayView
      matches={matches}
      lobbies={lobbies}
      catalog={catalog}
      venueId={venueId}
      playerUrl={communicationConfig.playerUrl}
    />
  )
  return (
    <HashRouter>
      <VenueInAddress venueId={venueId}>
        <AppShell surface="kiosk">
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
      </VenueInAddress>
    </HashRouter>
  )
}
