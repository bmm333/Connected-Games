import { useEffect, useState, type FormEvent } from 'react'
import { ScanLine } from 'lucide-react'
import { Link, useNavigate } from 'react-router'
import { Button, Input } from '@ui'
import type { QrScannerRepository } from '@domain/qr/QrScannerRepository'
import type { CreateGuestSession } from '@use-cases/auth/CreateGuestSessionUseCase'
import type { PairDevice } from '@use-cases/auth/PairDeviceUseCase'
import { useQrLogin } from './useQrLogin'
import '../AuthPage/auth-page.css'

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
    <main className="cg-auth-page">
      <div className="cg-auth-frame">
        <section className="cg-auth-form-panel">
          <div className="cg-brand">
            Connected Games
          </div>
          <header className="cg-auth-heading">
            <h1>{isKiosk ? 'Collega questo schermo' : 'Entra come ospite'}</h1>
            <p>
              {isKiosk
                ? 'Usa il codice generato nella console, in Dispositivi.'
                : 'Scegli il nome con cui giocare. Non serve un account.'}
            </p>
          </header>

          {isKiosk && (
            <Button
              type="button"
              variant="secondary"
              onClick={() => void scanQrCode()}
              disabled={!scannerAvailable || login.isLoading}
              className="mb-5 flex min-h-32 w-full flex-col items-center justify-center gap-3"
            >
              <ScanLine size={28} />
              <span className="font-semibold">
                {scannerAvailable ? 'Inquadra il QR Code' : 'Fotocamera non disponibile'}
              </span>
              <span className="text-sm">Puoi usare il codice manuale qui sotto</span>
            </Button>
          )}

          <form onSubmit={submit} className="cg-auth-form">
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
              <p role="alert" className="cg-auth-error">{error}</p>
            )}

            <Button
              type="submit"
              disabled={
                login.isLoading ||
                (isKiosk
                  ? code.trim().length === 0
                  : nickname.trim().length < 2 || nickname.trim().length > 24)
              }
              className="cg-auth-submit"
            >
              {login.isLoading
                ? 'Accesso in corso...'
                : isKiosk ? 'Associa dispositivo' : 'Continua come ospite'}
            </Button>
          </form>

          {!isKiosk && (
            <p className="cg-auth-switch">
              Hai già un account? <Link to="/login">Accedi</Link>
            </p>
          )}
        </section>
      </div>
    </main>
  )
}
