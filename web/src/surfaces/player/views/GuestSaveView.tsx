import { useState } from 'react'
import { Button, Card, Input, PageHeader } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

export function GuestSaveView() {
  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [saved, setSaved] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    setSaved(false)
    setSubmitting(true)
    try {
      await dependencies.auth.registerUser({
        displayName,
        email,
        password,
      })
      setSaved(true)
    } catch (reason: unknown) {
      setError(reason instanceof Error ? reason.message : 'Errore durante il salvataggio del profilo')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="cg-mobile-page space-y-6">
      <PageHeader
        back={{ to: '/lobby', label: 'Torna alla lobby' }}
        title="Salva il tuo profilo"
        description="Conserva risultati e statistiche anche su altri dispositivi."
      />
      <Card elevated>
        <form className="space-y-4" onSubmit={(event) => void handleSubmit(event)}>
          <Input label="Nome" value={displayName} onChange={(e) => setDisplayName(e.target.value)} placeholder="Come vuoi essere chiamato?" required />
          <Input label="Email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="nome@email.it" required />
          <Input label="Password" type="password" value={password} onChange={(e) => setPassword(e.target.value)} placeholder="Almeno 8 caratteri" required />
          {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
          {saved && <p role="status" className="text-sm text-[var(--cg-color-status-success)]">Profilo salvato correttamente.</p>}
          <Button type="submit" className="w-full" disabled={submitting}>
            {submitting ? 'Salvataggio…' : 'Salva e continua'}
          </Button>
        </form>
      </Card>
    </div>
  )
}
