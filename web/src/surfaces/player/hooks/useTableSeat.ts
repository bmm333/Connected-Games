import { useEffect } from 'react'
import { skipToken, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Table } from '@domain/catalog/TableLookup'
import { SeatHttpError, type MatchSide, type SeatRefusal, type SeatRequest } from '@domain/simulator'
import { isSessionEndedError } from '@shared/communication/sessionEnded'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

const SESSION_KEY = ['auth', 'session']
// The hub accepts a code for up to two minutes, so its answer can still come after NO_ANSWER.
const FOLLOW_MS = 150_000

/** The last request of this player at a table: no API tells who sits there, so the phone remembers it. */
interface SentRequest {
  readonly kind: 'JOIN' | 'LEAVE'
  readonly id: string
  readonly playerId?: string
  readonly side?: MatchSide
  readonly joinCode?: string
  readonly sentAt: number
  /** The match played while the seat was taken: the seat is for the one after it. */
  readonly matchBefore?: string
}

export interface TableSeat {
  readonly phase: 'free' | 'joining' | 'seated' | 'leaving'
  readonly side?: MatchSide
  readonly refusal?: SeatRefusal
}

function seatOf(sent: SentRequest | undefined, answer: SeatRequest | undefined, unreachable: boolean): TableSeat {
  if (!sent) return { phase: 'free' }
  const { kind, side } = sent
  const refusal = answer?.status === 'REFUSED' ? answer.reason : undefined
  if (!answer || answer.status === 'PENDING') {
    // Without this a phone that cannot ask any more would wait for ever.
    if (unreachable) return { phase: kind === 'JOIN' ? 'free' : 'seated', side, refusal: 'NO_ANSWER' }
    return { phase: kind === 'JOIN' ? 'joining' : 'leaving', side }
  }
  if (kind === 'LEAVE') {
    return answer.status === 'ACCEPTED' || refusal === 'NOT_SEATED'
      ? { phase: 'free' }
      : { phase: 'seated', side, refusal }
  }
  if (answer.status === 'ACCEPTED') return { phase: 'seated', side }
  // The side of the seat it already has is not in the answer.
  if (refusal === 'ALREADY_SEATED') return { phase: 'seated', refusal }
  return { phase: 'free', side, refusal }
}

export function useTableSeat(table: Table, joinCode: string | undefined, onMatchStarted: () => void) {
  const queryClient = useQueryClient()
  const sentKey = ['match', 'seat', table.id]
  const session = useQuery({
    queryKey: SESSION_KEY,
    queryFn: async () => (await dependencies.auth.getStoredSession()) ?? null,
  })
  const remembered = useQuery<SentRequest>({ queryKey: sentKey, queryFn: skipToken }).data
  // A new scan is a new try, and the seat of another player of this phone is not ours.
  const sent = remembered &&
    remembered.playerId === session.data?.playerId &&
    (joinCode === undefined || remembered.joinCode === joinCode)
    ? remembered
    : undefined

  const answer = useQuery({
    queryKey: ['match', 'seat-request', sent?.id],
    queryFn: sent ? () => dependencies.seats.getSeatRequest(sent.id) : skipToken,
    staleTime: 0,
    // The next round is the retry.
    retry: false,
    refetchInterval: ({ state }) => {
      if (!sent || Date.now() - sent.sentAt > FOLLOW_MS) return false
      if (!state.data || state.data.status === 'PENDING') return 1_000
      return state.data.reason === 'NO_ANSWER' ? 5_000 : false
    },
  })
  const seat = seatOf(sent, answer.data, answer.isError)

  const match = useQuery({
    queryKey: ['match', 'seat-match', table.id],
    queryFn: async () => (await dependencies.matches.getCurrentMatch(table.id)) ?? null,
    enabled: seat.phase === 'seated',
    staleTime: 0,
    retry: false,
    refetchInterval: 3_000,
  }).data
  const started = seat.phase === 'seated' && match?.status === 'IN_PROGRESS' &&
    match.id !== sent?.matchBefore &&
    match.sides.some((side) => side.participantId !== undefined && side.participantId === sent?.playerId)

  useEffect(() => {
    if (!started) return
    // The start clears the seats.
    queryClient.removeQueries({ queryKey: ['match', 'seat', table.id] })
    onMatchStarted()
  }, [onMatchStarted, queryClient, started, table.id])

  function remember(request: SeatRequest, details: Omit<SentRequest, 'id' | 'sentAt'>) {
    queryClient.setQueryData(['match', 'seat-request', request.id], request)
    queryClient.setQueryData<SentRequest>(sentKey, { ...details, id: request.id, sentAt: Date.now() })
  }

  function forgetEndedSession(error: Error) {
    if (isSessionEndedError(error) || (error instanceof SeatHttpError && error.status === 401)) {
      queryClient.setQueryData(SESSION_KEY, null)
    }
  }

  const take = useMutation({
    // Sent again on its own, it would be refused with ALREADY_SEATED.
    retry: false,
    mutationFn: async ({ side, displayName, code }: { side: MatchSide; displayName: string; code: string }) => {
      let player = session.data
      if (!player) {
        player = await dependencies.auth.createGuestSession(displayName)
        queryClient.setQueryData(SESSION_KEY, player)
      }
      const matchBefore = await dependencies.matches.getCurrentMatch(table.id).catch(() => undefined)
      const request = await dependencies.seats.takeSeat({
        tableId: table.id, venueId: table.venueId, side, joinCode: code, displayName,
      })
      remember(request, {
        kind: 'JOIN', playerId: player.playerId, side, joinCode: code, matchBefore: matchBefore?.id,
      })
    },
    onError: forgetEndedSession,
  })

  const leave = useMutation({
    retry: false,
    mutationFn: async () => {
      const request = await dependencies.seats.leaveSeat(table.id, table.venueId)
      remember(request, {
        kind: 'LEAVE', playerId: sent?.playerId, side: seat.side, joinCode: sent?.joinCode,
        matchBefore: sent?.matchBefore,
      })
    },
    onError: forgetEndedSession,
  })

  return { session, seat, take, leave }
}
