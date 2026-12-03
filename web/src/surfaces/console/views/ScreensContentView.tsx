import { Link } from 'react-router'
import { Card } from '@ui'
import { AdminSectionShell } from './AdminSectionShell'

export function ScreensContentView() {
  return (
    <AdminSectionShell title="Schermi e contenuti" description="Configura i contenuti mostrati sui display del locale.">
      <Card elevated className="space-y-3">
        <h2 className="font-semibold">Gestione contenuti non disponibile</h2>
        <p className="text-sm text-[var(--cg-color-label-secondary)]">
          Il backend non espone ancora API per elencare i display o pubblicarne i
          contenuti. Puoi comunque associare un Kiosk a un tavolo tramite Identity.
        </p>
        <Link to="/devices/add" className="cg-button cg-button-primary inline-flex">
          Genera codice di associazione
        </Link>
      </Card>
    </AdminSectionShell>
  )
}
