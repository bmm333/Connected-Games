import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { Button, Card, Input } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()
const scanner = dependencies.auth.scanner

export function TableScanView() {
  const navigate = useNavigate()
  const [code, setCode] = useState('')
  const [scannerAvailable, setScannerAvailable] = useState(false)
  const [error, setError] = useState<string>()

  useEffect(() => {
    let active = true
    void scanner.isAvailable().then(
      (available) => {
        if (active) setScannerAvailable(available)
      },
      (reason: unknown) => {
        if (active) {
          setError(reason instanceof Error ? reason.message : 'Scanner non disponibile')
        }
      },
    )
    return () => {
      active = false
      void scanner.stop()
    }
  }, [])

  async function scanTable() {
    setError(undefined)
    try {
      setCode(await scanner.scan())
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Lettura del QR non riuscita')
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const tableCode = code.trim()
    if (tableCode) navigate(`/table/${encodeURIComponent(tableCode)}`)
  }

  return (
    <div className="cg-mobile-page space-y-6">
      <header>
        <Link to="/lobby" className="text-sm text-[var(--cg-color-accent-label)]">← Lobby</Link>
        <h1 className="mt-3 text-2xl font-bold">Apri un tavolo</h1>
        <p className="mt-2 text-sm text-[var(--cg-color-label-secondary)]">
          Scansiona il QR del tavolo o inserisci il suo codice. Questo passaggio usa Catalog e non crea una sessione.
        </p>
      </header>
      <Card elevated className="space-y-4">
        <Button
          type="button"
          onClick={() => void scanTable()}
          disabled={!scannerAvailable}
          className="w-full"
        >
          {scannerAvailable ? 'Scansiona QR del tavolo' : 'Fotocamera non disponibile'}
        </Button>
        <form className="space-y-4" onSubmit={submit}>
          <Input
            label="Codice tavolo"
            value={code}
            onChange={(event) => setCode(event.target.value)}
            placeholder="Inserisci il codice"
            required
          />
          {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
          <Button type="submit" className="w-full" disabled={!code.trim()}>
            Cerca tavolo
          </Button>
        </form>
      </Card>
    </div>
  )
}
