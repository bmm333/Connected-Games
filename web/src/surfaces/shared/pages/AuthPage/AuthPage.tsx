import { useState, type FormEvent } from 'react'
import { Eye, EyeOff } from 'lucide-react'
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
      <div className="cg-auth-frame">
        <section className="cg-auth-form-panel">
          <div className="cg-brand">
            Connected Games
          </div>
          <header className="cg-auth-heading">
            <h1>{isRegistering ? 'Crea un account' : 'Accedi'}</h1>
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
              Vuoi provare senza account? <Link to={guestHref}>Continua come ospite</Link>
            </p>
          )}
          {isRegistering && (
            <p className="cg-auth-role-note">
              La registrazione crea un account giocatore. I ruoli operativi sono
              assegnati dagli amministratori.
            </p>
          )}
        </section>
      </div>
    </main>
  )
}
