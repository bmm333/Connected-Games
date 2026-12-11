import { useEffect, useState, type FormEvent } from 'react'
import { ScanLine, ShieldCheck, Sparkles } from 'lucide-react'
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
      <div className="cg-auth-orb cg-auth-orb-one" aria-hidden="true" />
      <div className="cg-auth-orb cg-auth-orb-two" aria-hidden="true" />
      <div className="cg-auth-frame">
        <section className="cg-auth-intro" aria-label="Connected Games">
          <div className="cg-auth-brand">
            <span className="cg-auth-brand-mark"><Sparkles size={19} /></span>
            <span>Connected Games</span>
          </div>
          <div className="cg-auth-intro-copy">
            <p className="cg-auth-kicker">Il gioco, connesso</p>
            <h1>{isKiosk ? 'Collega il tuo locale.' : 'Entra in partita, a modo tuo.'}</h1>
            <p className="cg-auth-description">
              {isKiosk
                ? 'Associa il dispositivo alla tua arena Connected Games.'
                : 'Crea una sessione ospite e scopri i locali e i tavoli disponibili.'}
            </p>
          </div>
          <div className="cg-auth-trust">
            <span className="cg-auth-trust-icon"><ShieldCheck size={17} /></span>
            <span>{isKiosk ? 'Connessione sicura al tuo locale' : 'Puoi creare un account anche in seguito'}</span>
          </div>
          <div className="cg-auth-decoration" aria-hidden="true">
            <span className="cg-auth-decoration-ring" />
            <span className="cg-auth-decoration-core" />
            <span className="cg-auth-decoration-dot" />
          </div>
        </section>

        <section className="cg-auth-form-panel">
          <div className="cg-auth-mobile-brand">
            <span className="cg-auth-brand-mark"><Sparkles size={19} /></span>
            Connected Games
          </div>
          <header className="cg-auth-heading">
            <p className="cg-auth-kicker">{isKiosk ? 'Configura dispositivo' : 'Accesso ospite'}</p>
            <h2>{isKiosk ? 'Associa il Kiosk' : 'Entra come guest'}</h2>
            <p>
              {isKiosk
                ? 'Scansiona il codice di associazione mostrato nella Console.'
                : 'Scegli un nickname per creare il tuo profilo giocatore temporaneo.'}
            </p>
          </header>

          {isKiosk && (
            <Button
              type="button"
              onClick={() => void scanQrCode()}
              disabled={!scannerAvailable || login.isLoading}
              className="mb-5 flex min-h-44 w-full flex-col items-center justify-center gap-3 border-2 border-dashed border-[var(--cg-color-accent)] bg-[var(--cg-color-accent-tinted)] text-[var(--cg-color-accent-label)]"
            >
              <ScanLine size={42} />
              <span className="font-semibold">
                {scannerAvailable ? 'Inquadra il QR Code' : 'Fotocamera non disponibile'}
              </span>
              <span className="text-xs text-neutral-500">Puoi usare il codice manuale qui sotto</span>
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
                : isKiosk ? 'Associa dispositivo' : 'Continua come guest'}
            </Button>
          </form>

          {!isKiosk && (
            <p className="cg-auth-switch">
              Hai già un account? <Link to="/login">Accedi</Link>
            </p>
          )}
          <p className="cg-auth-footer">
            {isKiosk ? 'Associazione sicura · Connected Games' : 'Accesso ospite · Connected Games'}
          </p>
        </section>
      </div>
    </main>
  )
}
