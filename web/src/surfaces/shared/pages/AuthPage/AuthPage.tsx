import { useState, type FormEvent } from 'react'
import { Eye, EyeOff, ShieldCheck, Sparkles } from 'lucide-react'
import { Link } from 'react-router'
import { Button, Input } from '@ui'
import type { LoginUserRequest, RegisterUserRequest } from '@domain/auth/AuthRepository'
import './auth-page.css'

export interface AuthPageProps {
  mode: 'login' | 'register'
  onLogin: (request: LoginUserRequest, remember: boolean) => Promise<void>
  onRegister?: (request: RegisterUserRequest) => Promise<void>
  onSuccess?: () => void
  showRemember?: boolean
  guestHref?: string
}

export function AuthPage({
  mode,
  onLogin,
  onRegister,
  onSuccess,
  showRemember = false,
  guestHref,
}: AuthPageProps) {
  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [remember, setRemember] = useState(false)
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState<string>()
  const [isSubmitting, setIsSubmitting] = useState(false)
  const isRegistering = mode === 'register'

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(undefined)
    setIsSubmitting(true)
    try {
      if (isRegistering) {
        if (onRegister === undefined) {
          throw new Error('La registrazione non è disponibile')
        }
        await onRegister({ displayName, email: email.trim(), password })
      } else {
        await onLogin({ email: email.trim(), password }, remember)
      }
      onSuccess?.()
    } catch (reason) {
      setError(
        reason instanceof Error
          ? reason.message
          : 'Autenticazione non riuscita',
      )
    } finally {
      setIsSubmitting(false)
    }
  }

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
            <h1>Entra nel tuo mondo di gioco.</h1>
            <p className="cg-auth-description">
              Un accesso sicuro per i tuoi risultati, il tuo locale e la tua
              community.
            </p>
          </div>
          <div className="cg-auth-trust">
            <span className="cg-auth-trust-icon"><ShieldCheck size={17} /></span>
            <span>Account protetto da Connected Games Identity</span>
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
            <p className="cg-auth-kicker">{isRegistering ? 'Nuovo account' : 'Bentornato'}</p>
            <h2>{isRegistering ? 'Crea il tuo account' : 'Accedi al tuo account'}</h2>
            <p>
              {isRegistering
                ? 'Salva i tuoi progressi e ritrovali ovunque.'
                : 'Inserisci le tue credenziali per continuare.'}
            </p>
          </header>

          <form className="cg-auth-form" onSubmit={(event) => void handleSubmit(event)}>
            {isRegistering && (
              <Input
                label="Nome"
                value={displayName}
                onChange={(event) => setDisplayName(event.target.value)}
                placeholder="Come vuoi essere chiamato?"
                autoComplete="name"
                minLength={2}
                maxLength={40}
                required
              />
            )}
            <Input
              label="Email"
              type="email"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              placeholder="nome@email.it"
              autoComplete="email"
              maxLength={254}
              required
            />
            <div className="cg-auth-password">
              <Input
                label="Password"
                type={showPassword ? 'text' : 'password'}
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                placeholder={isRegistering ? 'Almeno 8 caratteri' : 'La tua password'}
                autoComplete={isRegistering ? 'new-password' : 'current-password'}
                minLength={isRegistering ? 8 : undefined}
                maxLength={64}
                required
              />
              <button
                type="button"
                className="cg-auth-password-toggle"
                onClick={() => setShowPassword((visible) => !visible)}
                aria-label={showPassword ? 'Nascondi password' : 'Mostra password'}
                aria-pressed={showPassword}
              >
                {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>
            {showRemember && !isRegistering && (
              <label className="cg-auth-remember">
                <input
                  type="checkbox"
                  checked={remember}
                  onChange={(event) => setRemember(event.target.checked)}
                />
                <span>Ricorda questa sessione</span>
              </label>
            )}
            {error && <p role="alert" className="cg-auth-error">{error}</p>}
            <Button type="submit" disabled={isSubmitting} className="cg-auth-submit">
              {isSubmitting
                ? isRegistering ? 'Creazione account…' : 'Accesso…'
                : isRegistering ? 'Crea account' : 'Accedi'}
            </Button>
          </form>

          {onRegister !== undefined && (
            <p className="cg-auth-switch">
              {isRegistering ? 'Hai già un account?' : 'Non hai ancora un account?'}{' '}
              <Link to={isRegistering ? '/login' : '/register'}>
                {isRegistering ? 'Accedi' : 'Registrati'}
              </Link>
            </p>
          )}
          {guestHref !== undefined && !isRegistering && (
            <p className="cg-auth-switch">
              Vuoi provare senza account? <Link to={guestHref}>Continua come guest</Link>
            </p>
          )}
          {isRegistering && (
            <p className="cg-auth-role-note">
              La registrazione crea un account giocatore. I ruoli operativi sono
              assegnati dagli amministratori.
            </p>
          )}
          <p className="cg-auth-footer">Accesso sicuro · Connected Games</p>
        </section>
      </div>
    </main>
  )
}
