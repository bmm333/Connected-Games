import { useEffect } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { isSessionEndedError } from '@shared/communication/sessionEnded'

/** When a page finds out that the session is over, the player goes back to the nickname form. */
export function useSessionEndedRedirect() {
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  useEffect(() => queryClient.getQueryCache().subscribe((event) => {
    if (event.type !== 'updated' || event.action.type !== 'error') return
    if (!isSessionEndedError(event.action.error)) return
    queryClient.removeQueries({ queryKey: ['auth'] })
    void navigate('/', { replace: true })
  }), [navigate, queryClient])
}
