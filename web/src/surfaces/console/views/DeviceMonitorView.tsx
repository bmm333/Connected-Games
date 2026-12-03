import { Link } from 'react-router'
import { Card } from '@ui'

export function DeviceMonitorView() {
  return (
    <div className="space-y-6">
      <div className="flex justify-between items-center pb-4 border-b border-neutral-800">
        <div>
          <h1 className="text-3xl font-bold">Monitoraggio Hardware & Dispositivi</h1>
          <p className="text-sm text-neutral-400">Verifica lo stato delle postazioni fisiche</p>
        </div>
        <Link
          to="/devices/add"
          className="px-4 py-2 text-sm font-medium rounded-lg bg-neutral-900 border border-neutral-800 text-neutral-300 hover:bg-neutral-800 transition"
        >
          Aggiungi hub
        </Link>
      </div>

      <Card elevated className="space-y-3">
        <h2 className="font-semibold">Stato e comandi non disponibili</h2>
        <p className="text-sm text-neutral-400">
          Identity permette di associare un dispositivo a un tavolo, ma i servizi
          presenti non espongono API per elencare dispositivi, leggerne lo stato o
          inviare comandi. Non mostro quindi dati simulati come se fossero reali.
        </p>
        <Link to="/devices/add" className="cg-button cg-button-primary inline-flex">
          Genera codice di associazione
        </Link>
      </Card>
    </div>
  )
}
