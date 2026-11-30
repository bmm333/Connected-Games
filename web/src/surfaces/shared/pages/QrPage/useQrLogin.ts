import { useMutation } from '@tanstack/react-query'
import type { CreateGuestSession } from '@use-cases/auth/CreateGuestSessionUseCase'
import type { PairDevice } from '@use-cases/auth/PairDeviceUseCase'

export function useQrLogin(
  createGuestSession: CreateGuestSession,
  pairDevice: PairDevice,
) {
  const mutation = useMutation({
    mutationFn: async (input: {
      mode: 'guest'
      nickname: string
    } | {
      mode: 'pair'
      code: string
    }) => {
      if (input.mode === 'guest') {
        return createGuestSession(input.nickname)
      }
      return pairDevice(input.code)
    },
  })

  return {
    ...mutation,
    isLoading: mutation.isPending,
    isSuccess: mutation.isSuccess,
    error: mutation.error,
  }
}
