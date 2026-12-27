import { ROLE_LABELS } from '../roleLabels'
import { Link, Outlet, useLocation } from 'react-router'
import {
  BarChart3,
  Building2,
  Cpu,
  FlaskConical,
  Gamepad2,
  LayoutDashboard,
  Radio,
  SlidersHorizontal,
  Table2,
  Trophy,
  UserRound,
} from 'lucide-react'
import type { Permission } from '@domain/console/auth/Role'
import { Button, ThemeToggle } from '@ui'
import { useConsoleAuth } from '../auth/useConsoleAuth'

interface NavItem {
  label: string
  to: string
  permission: Permission
  icon: typeof Radio
}

/** What is used during an evening first, then the setup, then the tools. */
const navigation: readonly (readonly NavItem[])[] = [
  [
    { label: 'Panoramica', to: '/overview', permission: 'overview:view', icon: LayoutDashboard },
    { label: 'Partite live', to: '/live', permission: 'tables:read', icon: Radio },
    { label: 'Comandi tavolo', to: '/commands', permission: 'tables:write', icon: SlidersHorizontal },
    { label: 'Tornei', to: '/tournaments', permission: 'tournaments:write', icon: Trophy },
    { label: 'Statistiche', to: '/statistics', permission: 'overview:view', icon: BarChart3 },
  ],
  [
    { label: 'Tavoli', to: '/tables', permission: 'tables:read', icon: Table2 },
    { label: 'Locali', to: '/venues', permission: 'tables:read', icon: Building2 },
    { label: 'Tipi di gioco', to: '/game-types', permission: 'tables:read', icon: Gamepad2 },
    { label: 'Dispositivi', to: '/devices', permission: 'devices:read', icon: Cpu },
  ],
  [
    { label: 'Simulatore', to: '/simulator', permission: 'overview:view', icon: FlaskConical },
    { label: 'Profilo', to: '/users/me', permission: 'overview:view', icon: UserRound },
  ],
]


export function ConsoleShellLayout() {
  const location = useLocation()
  const { session, canAccess, logout } = useConsoleAuth()
  const groups = navigation
    .map((group) => group.filter(({ permission }) => canAccess(permission)))
    .filter((group) => group.length > 0)
  const isActive = (to: string) =>
    location.pathname === to || location.pathname.startsWith(`${to}/`)

  return (
    <div className="cg-app-shell cg-app-shell-console">
      <aside className="cg-sidebar">
        <Link to="/overview" className="cg-brand">
          Partita Console
        </Link>
        <nav className="cg-sidebar-nav" aria-label="Navigazione Console">
          {groups.map((group, index) => (
            <div key={group[0].to} className={index > 0 ? 'cg-nav-group' : undefined}>
              {group.map(({ label, to }) => (
                <Link
                  key={to}
                  to={to}
                  className={`cg-nav-link${isActive(to) ? ' is-active' : ''}`}
                  aria-current={isActive(to) ? 'page' : undefined}
                >
                  <span>{label}</span>
                </Link>
              ))}
            </div>
          ))}
        </nav>
      </aside>
      <div className="cg-main">
        <header className="cg-topbar">
          <Link to="/overview" className="cg-brand">
            Partita
          </Link>
          <div className="cg-topbar-actions min-w-0">
            <span aria-label="Utente corrente" className="flex min-w-0 items-center gap-3 text-sm">
              {session?.user.avatar && (
                <img src={session.user.avatar} alt="" className="h-8 w-8 rounded-full" />
              )}
              <span className="min-w-0 text-right">
                <span className="block truncate font-semibold">{session?.user.name}</span>
                <span className="block truncate text-[var(--cg-color-label-secondary)]">
                  {session && ROLE_LABELS[session.role]}
                </span>
              </span>
            </span>
            <ThemeToggle />
            <Button variant="ghost" onClick={() => void logout()}>
              Esci
            </Button>
          </div>
        </header>
        <main className="cg-content">
          <Outlet />
        </main>
      </div>
      <nav className="cg-mobile-nav" aria-label="Navigazione Console">
        {groups.flat().map(({ label, to, icon: Icon }) => (
          <Link
            key={to}
            to={to}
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
