import { useQueryClient } from '@tanstack/react-query'
import { useLocation, useNavigate } from 'react-router'
import type { LoginUserRequest, RegisterUserRequest } from '@domain/auth/AuthRepository'
import { getPlayerDependencies } from '../../composition-root'
import { AuthPage } from '@surfaces/shared/pages/AuthPage/AuthPage'

const dependencies = getPlayerDependencies()

export function PlayerAuthPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const queryClient = useQueryClient()
  const mode = location.pathname.endsWith('/register') ? 'register' : 'login'

  async function handleLogin(request: LoginUserRequest) {
    await dependencies.auth.loginUser(request)
  }

  async function handleRegister(request: RegisterUserRequest) {
    await dependencies.auth.registerUser(request)
  }

  function handleSuccess() {
    // The pages may have cached the previous session, or that there was none.
    queryClient.removeQueries({ queryKey: ['auth'] })
    const from = (location.state as { from?: { pathname: string } } | null)
      ?.from?.pathname
    navigate(from ?? '/profile', { replace: true })
  }

  return (
    <AuthPage
      mode={mode}
      onLogin={handleLogin}
      onRegister={handleRegister}
      onSuccess={handleSuccess}
      guestHref="/"
    />
  )
}
