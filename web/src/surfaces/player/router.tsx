import { HashRouter, Routes, Route, useLocation } from 'react-router'
import { LobbyView } from './views/LobbyView'
import { MatchView } from './views/MatchView'
import { ProfileView } from './views/ProfileView'
import { TableLookupView } from './views/TableLookupView'
import { PlayerQrPage } from './pages/QrPage/QrPage'
import { StatisticsView } from './views/StatisticsView'
import { GuestSaveView } from './views/GuestSaveView'
import { TableScanView } from './views/TableScanView'
import { AppShell } from '@ui'
import { PlayerAuthPage } from './pages/AuthPage/PlayerAuthPage'

/**
 * Dedicated, lightweight router for the Player surface.
 * Uses HashRouter for robust behavior in Capacitor WebViews & PWA offline states.
 */
export function PlayerRouter() {
  return (
    <HashRouter>
      <PlayerRoutes />
    </HashRouter>
  )
}

function PlayerRoutes() {
  const location = useLocation()
  const routes = (
    <Routes>
      <Route path="/" element={<PlayerQrPage />} />
      <Route path="/login" element={<PlayerAuthPage />} />
      <Route path="/register" element={<PlayerAuthPage />} />
      <Route path="/lobby" element={<LobbyView />} />
      <Route path="/match/:id" element={<MatchView />} />
      <Route path="/profile" element={<ProfileView />} />
      <Route path="/statistics" element={<StatisticsView />} />
      <Route path="/guest/save" element={<GuestSaveView />} />
      <Route path="/table/:code" element={<TableLookupView />} />
      <Route path="/scan-table" element={<TableScanView />} />
    </Routes>
  )

  if (location.pathname === '/login' || location.pathname === '/register') {
    return routes
  }

  return (
    <AppShell
      surface="player"
      title="Player arena"
      subtitle="Gioca, controlla i risultati e migliora il tuo punteggio"
    >
      {routes}
    </AppShell>
  )
}
