/**
 * A problem with config.json on the hub, shown on the page: on a TV in a venue nobody opens the developer tools,
 * so a message only in the console would never be read.
 */
export function VenueConfigAlert({ problems }: { problems: readonly string[] }) {
  if (problems.length === 0) return null
  return (
    <div
      role="alert"
      className="relative z-50 border-b border-[var(--cg-color-status-warning)] bg-[var(--cg-color-bg-elevated)] px-4 py-3 text-center text-sm text-[var(--cg-color-status-warning)]"
    >
      <strong>Configurazione del locale da controllare.</strong>{' '}
      {problems.join(' · ')}. Senza il broker del locale questa pagina non riceve i dati dai tavoli: controlla config.json sull’hub.
    </div>
  )
}
