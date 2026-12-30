import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { joinCodeFromQr, tableCodeFromQr } from '@shared/communication/config'
import { Button, Card, Input, PageHeader } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()
const scanner = dependencies.auth.scanner

export function TableScanView() {
  const navigate = useNavigate()
  const videoRef = useRef<HTMLVideoElement>(null)
  const cancelled = useRef(false)
  const [code, setCode] = useState('')
  const [scannerAvailable, setScannerAvailable] = useState(false)
  const [scanning, setScanning] = useState(false)
  const [error, setError] = useState<string>()

  useEffect(() => {
    let active = true
    void scanner.isAvailable().then(
      (available) => {
        if (active) setScannerAvailable(available)
      },
      () => undefined,
    )
    return () => {
      active = false
      void scanner.stop()
    }
  }, [])

  function openTable(text: string) {
    const tableCode = tableCodeFromQr(text)
    const joinCode = joinCodeFromQr(text)
    if (!tableCode) return
    void navigate(`/table/${encodeURIComponent(tableCode)}${joinCode ? `?join=${encodeURIComponent(joinCode)}` : ''}`)
  }

  async function scanTable() {
    setError(undefined)
    cancelled.current = false
    setScanning(true)
    try {
      const text = await scanner.scan(videoRef.current ?? undefined)
      // The join code lasts a minute: straight to the table.
      if (joinCodeFromQr(text)) openTable(text)
      else setCode(tableCodeFromQr(text))
    } catch {
      if (!cancelled.current) {
        setError('Non riesco a leggere il QR. Controlla il permesso della fotocamera o scrivi il codice.')
      }
    } finally {
      setScanning(false)
    }
  }

  function cancelScan() {
    cancelled.current = true
    void scanner.stop()
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    openTable(code)
  }

  return (
    <div className="cg-mobile-page space-y-6">
      <PageHeader
        title="Apri un tavolo"
        description="Scansiona il QR del tavolo o scrivi il codice stampato sotto."
      />
      <Card elevated className="space-y-4">
        <video
          ref={videoRef}
          muted
          playsInline
          aria-label="Anteprima della fotocamera"
          className={scanning ? 'aspect-square w-full bg-black object-cover' : 'hidden'}
        />
        {scanning ? (
          <Button type="button" variant="secondary" onClick={cancelScan} className="w-full">Annulla</Button>
        ) : (
          <Button
            type="button"
            onClick={() => void scanTable()}
            disabled={!scannerAvailable}
            className="w-full"
          >
            {scannerAvailable ? 'Scansiona QR del tavolo' : 'Fotocamera non disponibile'}
          </Button>
        )}
        <form className="space-y-4" onSubmit={submit}>
          <Input
            label="Codice tavolo"
            value={code}
            onChange={(event) => setCode(event.target.value)}
            placeholder="Inserisci il codice"
            // The catalog wants the exact code: a phone must not change its letters.
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            autoComplete="off"
            required
          />
          {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
          <Button type="submit" variant="secondary" className="w-full" disabled={!code.trim()}>
            Cerca tavolo
          </Button>
        </form>
      </Card>
    </div>
  )
}
