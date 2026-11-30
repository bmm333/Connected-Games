import { useEffect, useState, type FormEvent } from 'react'
import { ScanLine, ShieldCheck } from 'lucide-react'
import { useNavigate } from 'react-router'
import { Button, Card, Input } from '@ui'
import type { QrScannerRepository } from '@domain/qr/QrScannerRepository'
import type { CreateGuestSession } from '@use-cases/auth/CreateGuestSessionUseCase'
import type { PairDevice } from '@use-cases/auth/PairDeviceUseCase'
import { useQrLogin } from './useQrLogin'

interface QrPageProps {
  surface: 'player' | 'kiosk'
  scanner: QrScannerRepository
  createGuestSession: CreateGuestSession
  pairDevice: PairDevice
  destination: string
}

export function QrPage({
  surface,
  scanner,
  createGuestSession,
  pairDevice,
  destination,
}: QrPageProps) {
  const navigate = useNavigate()
  const [code, setCode] = useState('')
  const [nickname, setNickname] = useState('')
  const [scannerAvailable, setScannerAvailable] = useState(false)
  const [scanError, setScanError] = useState<string | undefined>()
  const isKiosk = surface === 'kiosk'
  const login = useQrLogin(createGuestSession, pairDevice)

  useEffect(() => {
    if (!isKiosk) return
    let active = true
    void scanner.isAvailable().then((available) => {
      if (active) setScannerAvailable(available)
    })
    return () => {
      active = false
      void scanner.stop()
    }
  }, [isKiosk, scanner])

  useEffect(() => {
    if (login.isSuccess) {
      navigate(destination, { replace: true })
    }
  }, [destination, login.isSuccess, navigate])

  async function scanQrCode() {
    setScanError(undefined)
    try {
      setCode(await scanner.scan())
    } catch (error) {
      setScanError(error instanceof Error ? error.message : 'QR scan failed')
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!isKiosk) {
      login.mutate({ mode: 'guest', nickname })
      return
    }
    login.mutate({ mode: 'pair', code })
  }

  const error = scanError ?? (login.error instanceof Error ? login.error.message : undefined)

  return (
    <main className="min-h-screen flex items-center justify-center p-6">
      <section className="w-full max-w-md space-y-8">
        <header className="text-center space-y-3">
          <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-[var(--cg-color-accent-tinted)] text-[var(--cg-color-accent-label)]">
            <ShieldCheck size={28} />
          </div>
          <p className="text-xs font-semibold uppercase tracking-[0.2em] text-[var(--cg-color-accent-label)]">
            Connected Games
          </p>
          <h1 className="text-3xl font-bold tracking-tight">
            {isKiosk ? 'Associa il Kiosk' : 'Entra come guest'}
          </h1>
          <p className="text-sm text-neutral-400">
            {isKiosk
              ? 'Scansiona il codice di associazione mostrato nella Console.'
              : 'Scegli un nickname per creare il tuo profilo giocatore temporaneo.'}
          </p>
        </header>

        <Card elevated className="space-y-6">
          {isKiosk && (
            <Button
              type="button"
              onClick={() => void scanQrCode()}
              disabled={!scannerAvailable || login.isLoading}
              className="flex min-h-44 w-full flex-col items-center justify-center gap-3 border-2 border-dashed border-[var(--cg-color-accent)] bg-[var(--cg-color-accent-tinted)] text-[var(--cg-color-accent-label)]"
            >
              <ScanLine size={42} />
              <span className="font-semibold">
                {scannerAvailable ? 'Inquadra il QR Code' : 'Fotocamera non disponibile'}
              </span>
              <span className="text-xs text-neutral-500">Puoi usare il codice manuale qui sotto</span>
            </Button>
          )}

          <form onSubmit={submit} className="space-y-4">
            {isKiosk ? (
              <Input
                label="Codice di associazione"
                value={code}
                onChange={(event) => setCode(event.target.value)}
                placeholder="Inserisci il codice"
                autoComplete="one-time-code"
              />
            ) : (
              <Input
                label="Nickname"
                value={nickname}
                onChange={(event) => setNickname(event.target.value)}
                placeholder="Come vuoi essere chiamato?"
                autoComplete="nickname"
                maxLength={24}
                required
              />
            )}

            {error !== undefined && (
              <p role="alert" className="rounded-lg bg-[color-mix(in_srgb,var(--cg-color-status-destructive)_16%,transparent)] px-3 py-2 text-sm text-[var(--cg-color-status-destructive)]">
                {error}
              </p>
            )}

            <Button
              type="submit"
              disabled={
                login.isLoading ||
                (isKiosk
                  ? code.trim().length === 0
                  : nickname.trim().length < 2 || nickname.trim().length > 24)
              }
              className="w-full"
            >
              {login.isLoading
                ? 'Accesso in corso...'
                : isKiosk ? 'Associa dispositivo' : 'Continua come guest'}
            </Button>
          </form>
        </Card>
      </section>
    </main>
  )
}
