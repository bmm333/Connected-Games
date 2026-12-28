import { render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { userEvent } from '../../../../test/test-utils'
import { AuthPage } from './AuthPage'

describe('AuthPage', () => {
  it('links Player login to the separate guest entry page when configured', () => {
    render(
      <MemoryRouter initialEntries={['/login']}>
        <AuthPage
          mode="login"
          onLogin={vi.fn().mockResolvedValue(undefined)}
          guestHref="/"
        />
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: 'Continua come ospite' }))
      .toHaveAttribute('href', '/')
  })

  it('registers a player account using the existing Identity registration flow', async () => {
    const onRegister = vi.fn().mockResolvedValue(undefined)
    const onSuccess = vi.fn()
    render(
      <MemoryRouter initialEntries={['/register']}>
        <AuthPage
          mode="register"
          onLogin={vi.fn().mockResolvedValue(undefined)}
          onRegister={onRegister}
          onSuccess={onSuccess}
        />
      </MemoryRouter>,
    )
    const user = userEvent.setup()

    await user.type(screen.getByLabelText('Nome'), 'Player One')
    await user.type(screen.getByLabelText('Email'), 'player@example.test')
    await user.type(screen.getByLabelText('Password'), 'secure-password')
    await user.click(screen.getByRole('button', { name: 'Crea account' }))

    await waitFor(() => {
      expect(onRegister).toHaveBeenCalledWith({
        displayName: 'Player One',
        email: 'player@example.test',
        password: 'secure-password',
      })
    })
    expect(onSuccess).toHaveBeenCalledOnce()
  })
})
