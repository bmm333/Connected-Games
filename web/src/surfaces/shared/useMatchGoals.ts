import { useEffect } from 'react'
import { useQuery } from '@tanstack/react-query'
import {
  goalsFromTimeline,
  matchGoals,
  type Match,
  type MatchRestClient,
  type ObservedGoals,
} from '@domain/simulator'

/** The goals of a match, from its timeline and from those seen live: who scored, when, and the score after it. */
export function useMatchGoals(
  matches: Partial<Pick<MatchRestClient, 'getMatchTimeline'>>,
  match: Match | undefined,
  observed?: ObservedGoals,
) {
  const total = match?.sides.reduce((sum, side) => sum + side.score, 0) ?? 0
  const timelineQuery = useQuery({
    queryKey: ['match', 'timeline', match?.id],
    queryFn: async () => (await matches.getMatchTimeline?.(match!.id)) ?? [],
    enabled: Boolean(match?.id && matches.getMatchTimeline),
    // The timeline can reach the service after the score: ask again, without hurry, while the match goes on.
    refetchInterval: ({ state }) =>
      match?.status === 'IN_PROGRESS' && state.data && goalsFromTimeline(state.data).length < total
        ? 10_000
        : false,
  })
  const { data, refetch } = timelineQuery
  const known = data ? goalsFromTimeline(data).length : undefined

  // Read the timeline at once when the score moves past it. `known` is not a dependency: a service that is behind
  // must not be asked in a loop.
  useEffect(() => {
    if (known !== undefined && known < total) void refetch()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [total, match?.status, refetch])

  return {
    ...(match ? matchGoals(match, data, observed) : { goals: [], missing: 0 }),
    isError: timelineQuery.isError,
    isPending: timelineQuery.isPending && timelineQuery.fetchStatus !== 'idle',
  }
}
