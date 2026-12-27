import type { Role } from '@domain/console/auth/Role'

/** The roles of the console as shown to people. */
export const ROLE_LABELS: Record<Role, string> = {
  player: 'Giocatore',
  venue_manager: 'Gestore del locale',
  game_admin: 'Amministratore giochi',
  platform_admin: 'Amministratore',
}
