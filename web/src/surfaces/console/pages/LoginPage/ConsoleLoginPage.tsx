import { useLocation, useNavigate } from 'react-router'
import type { ConsoleLoginRequest } from '@domain/console/auth/AuthConsoleRepository'
import { AuthPage } from '@surfaces/shared/pages/AuthPage/AuthPage'
import { useConsoleAuth } from '../../auth/useConsoleAuth'

export function ConsoleLoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { login } = useConsoleAuth()

  async function handleLogin(
    credentials: Omit<ConsoleLoginRequest, 'remember'>,
    remember: boolean,
  ) {
    const request: ConsoleLoginRequest = { ...credentials, remember }
    await login(request)
  }

  function handleSuccess() {
    const from = (location.state as { from?: { pathname: string } } | null)
      ?.from?.pathname
    navigate(from ?? '/overview', { replace: true })
  }

  return (
    <AuthPage
      mode="login"
      onLogin={handleLogin}
      onSuccess={handleSuccess}
      showRemember
    />
  )
}
