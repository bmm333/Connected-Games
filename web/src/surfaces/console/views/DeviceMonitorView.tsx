import { Link } from 'react-router'
import { AdminSectionShell } from './AdminSectionShell'

export function DeviceMonitorView() {
  return (
    <AdminSectionShell
      title="Dispositivi"
      description="Collega un hub o uno schermo a un tavolo con un codice. L’elenco dei dispositivi già collegati non è ancora disponibile."
    >
      <Link to="/devices/add" className="cg-button cg-button-primary">Genera codice di associazione</Link>
    </AdminSectionShell>
  )
}
