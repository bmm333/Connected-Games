import { useEffect, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { QrPage as SharedQrPage } from '@surfaces/shared/pages/QrPage/QrPage'
import { getPlayerDependencies } from '../../composition-root'

const dependencies = getPlayerDependencies()

/** The entry page: it asks for a nickname only when the player has no session yet. */
export function PlayerQrPage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [needsSession, setNeedsSession] = useState(false)

  useEffect(() => {
    let active = true
    void dependencies.auth.getStoredSession().then(
      (session) => {
        if (!active) return
        if (session) navigate('/lobby', { replace: true })
        else setNeedsSession(true)
      },
      () => {
        if (active) setNeedsSession(true)
      },
    )
    return () => {
      active = false
    }
  }, [navigate])

  if (!needsSession) return null
  return (
    <SharedQrPage
      surface="player"
      destination="/lobby"
      scanner={dependencies.auth.scanner}
      createGuestSession={async (nickname) => {
        const session = await dependencies.auth.createGuestSession(nickname)
        // The pages may have cached that there was no session.
        queryClient.removeQueries({ queryKey: ['auth'] })
        return session
      }}
      pairDevice={dependencies.auth.pairDevice}
    />
  )
}
