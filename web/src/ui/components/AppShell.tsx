import { Link, useLocation } from 'react-router'
import { BarChart3, House, ListOrdered, ScanLine, Trophy, UserRound } from 'lucide-react'
import type { ReactNode } from 'react'
import { ThemeToggle } from './ThemeToggle'
import { useNetworkStatus } from '@shared/offline/useNetworkStatus'

/** The console has its own shell, which depends on the permissions of the user. */
export type AppSurface = 'player' | 'kiosk'

interface NavItem {
  label: string
  to: string
  icon: typeof House
}

const navigation: Record<AppSurface, NavItem[]> = {
  player: [
    { label: 'Lobby', to: '/lobby', icon: House },
    { label: 'Tavolo', to: '/scan-table', icon: ScanLine },
    { label: 'Statistiche', to: '/statistics', icon: BarChart3 },
    { label: 'Profilo', to: '/profile', icon: UserRound },
  ],
  kiosk: [
    { label: 'Inizio', to: '/attract', icon: House },
    { label: 'Classifica', to: '/leaderboard', icon: ListOrdered },
    { label: 'Tornei', to: '/tournaments', icon: Trophy },
    { label: 'Statistiche', to: '/statistics', icon: BarChart3 },
  ],
}

// The scoreboard of a table takes the whole screen and shows its own connection status.
const SCOREBOARD_PATHS = ['/live', '/final', '/offline']

interface AppShellProps {
  surface: AppSurface
  children: ReactNode
}

/** Read out by screen readers in both cases, seen only when something is wrong. */
function NetworkStatus({ online, floating = false }: { online: boolean; floating?: boolean }) {
  return (
    <span
      className={online ? 'sr-only' : `cg-network-offline${floating ? ' is-floating' : ''}`}
      role="status"
      aria-live="polite"
    >
      {online ? 'Online' : 'Offline'}
    </span>
  )
}

export function AppShell({ surface, children }: AppShellProps) {
  const location = useLocation()
  const networkOnline = useNetworkStatus()
  if (surface === 'kiosk' && SCOREBOARD_PATHS.includes(location.pathname)) return <>{children}</>
  if (location.pathname === '/' ||
    (surface === 'kiosk' && location.pathname === '/statistics')) {
    return (
      <>
        {surface === 'kiosk' && <NetworkStatus online={networkOnline} floating />}
        {children}
      </>
    )
  }
  const items = navigation[surface]
  const isActive = (to: string) =>
    location.pathname === to || location.pathname.startsWith(`${to}/`)
  // Every page of the kiosk is about its venue, so the menu keeps it.
  const venueId = surface === 'kiosk' ? new URLSearchParams(location.search).get('venueId') : null
  const destination = (to: string) =>
    venueId ? `${to}?venueId=${encodeURIComponent(venueId)}` : to
  const home = destination(surface === 'player' ? '/lobby' : '/attract')

  return (
    <div className={`cg-app-shell cg-app-shell-${surface}`}>
      <aside className="cg-sidebar">
        <Link to={home} className="cg-brand">
          <span>Partita</span>
        </Link>
        <nav className="cg-sidebar-nav" aria-label="Navigazione principale">
          {items.map(({ label, to }) => (
            <Link
              key={to}
              to={destination(to)}
              className={`cg-nav-link${isActive(to) ? ' is-active' : ''}`}
              aria-current={isActive(to) ? 'page' : undefined}
            >
              <span>{label}</span>
            </Link>
          ))}
        </nav>
      </aside>
      <div className="cg-main">
        <header className="cg-topbar">
          <Link to={home} className="cg-brand">
            <span>Partita</span>
          </Link>
          <div className="cg-topbar-actions">
            <NetworkStatus online={networkOnline} />
            <ThemeToggle />
          </div>
        </header>
        <main className="cg-content">{children}</main>
      </div>
      <nav className="cg-mobile-nav" aria-label="Navigazione mobile">
        {items.map(({ label, to, icon: Icon }) => (
          <Link
            key={to}
            to={destination(to)}
            className={`cg-mobile-nav-link${isActive(to) ? ' is-active' : ''}`}
            aria-current={isActive(to) ? 'page' : undefined}
          >
            <Icon aria-hidden="true" />
            <span>{label}</span>
          </Link>
        ))}
      </nav>
    </div>
  )
}
