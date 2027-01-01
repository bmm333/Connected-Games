import { Link } from 'react-router'
import { AdminSectionShell } from './AdminSectionShell'

export function ScreensContentView() {
  return (
    <AdminSectionShell
      title="Schermi e contenuti"
      description="I contenuti degli schermi non si possono ancora cambiare da qui. Puoi collegare uno schermo a un tavolo."
    >
      <Link to="/devices/add" className="cg-button cg-button-primary">Genera codice di associazione</Link>
    </AdminSectionShell>
  )
}
