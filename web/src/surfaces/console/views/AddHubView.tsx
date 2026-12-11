import { useState } from 'react'
import { Button, Card, Input } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

export function AddHubView() {
  const { identityDevices } = useConsoleDependencies()
  const [venueId, setVenueId] = useState('')
  const [tableId, setTableId] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [pairingCode, setPairingCode] = useState<{ code: string; expiresAt: string } | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    setPairingCode(null)
    setSubmitting(true)
    try {
      setPairingCode(await identityDevices.createPairingCode(venueId, tableId))
    } catch (reason: unknown) {
      setError(reason instanceof Error ? reason.message : 'Errore durante la registrazione del dispositivo')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AdminSectionShell title="Aggiungi hub" description="Collega un nuovo hub o display al locale generando un codice di associazione.">
      <Card elevated className="mx-auto max-w-2xl">
        <form className="space-y-5" onSubmit={(event) => void handleSubmit(event)}>
          <Input label="ID Locale (UUID)" value={venueId} onChange={(e) => setVenueId(e.target.value)} placeholder="018f..." required />
          <Input label="ID Tavolo (UUID)" value={tableId} onChange={(e) => setTableId(e.target.value)} placeholder="018f..." required />
          {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
          {pairingCode && (
            <p role="status" className="text-sm text-[var(--cg-color-status-success)]">
              Codice generato: <strong className="font-mono">{pairingCode.code}</strong> (scade il {new Date(pairingCode.expiresAt).toLocaleTimeString('it-IT')})
            </p>
          )}
          <Button type="submit" className="w-full" disabled={submitting}>
            {submitting ? 'Generazione…' : 'Genera codice di associazione'}
          </Button>
        </form>
      </Card>
    </AdminSectionShell>
  )
}
