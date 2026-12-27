import type { Match, MatchSide, MatchTimelineEntry } from './MatchEvent'

/** One goal, with the score right after it. */
export interface MatchGoal {
  readonly side: MatchSide
  readonly occurredAt: string
  readonly red: number
  readonly blue: number
}

/** The goals seen live while a page follows a match. */
export interface ObservedGoals {
  readonly matchId: string
  readonly red: number
  readonly blue: number
  readonly goals: readonly MatchGoal[]
}

function scoreOf(match: Match, side: MatchSide): number {
  return match.sides.find((item) => item.side === side)?.score ?? 0
}

/**
 * Compares an update of the match with the previous one. When the score moved by more than one goal (after a
 * reconnection, for instance) their order is unknown: they are left to the timeline instead of being guessed.
 */
export function observeGoals(
  previous: ObservedGoals | undefined,
  match: Match,
  seenAt: string,
): ObservedGoals {
  const red = scoreOf(match, 'RED')
  const blue = scoreOf(match, 'BLUE')
  if (previous?.matchId !== match.id) return { matchId: match.id, red, blue, goals: [] }
  if (previous.red === red && previous.blue === blue) return previous

  const redGoals = red - previous.red
  const blueGoals = blue - previous.blue
  const single = Math.min(redGoals, blueGoals) === 0 && redGoals + blueGoals === 1
  return {
    matchId: match.id,
    red,
    blue,
    goals: single
      ? [...previous.goals, { side: redGoals === 1 ? 'RED' : 'BLUE', occurredAt: seenAt, red, blue }]
      : previous.goals,
  }
}

/** The goals of a timeline, each with the score right after it. */
export function goalsFromTimeline(timeline: readonly MatchTimelineEntry[]): readonly MatchGoal[] {
  let red = 0
  let blue = 0
  const goals: MatchGoal[] = []
  for (const entry of [...timeline].sort((left, right) => left.seq - right.seq)) {
    if (entry.type !== 'GoalScored' || !entry.side) continue
    if (entry.side === 'RED') red += 1
    else blue += 1
    goals.push({ side: entry.side, occurredAt: entry.occurredAt, red, blue })
  }
  return goals
}

/**
 * All the known goals of a match, first to last. The timeline of the service is the reference; the goals seen live
 * fill in those that it does not have yet. `missing` counts the goals of the score that neither of them knows.
 */
export function matchGoals(
  match: Match,
  timeline: readonly MatchTimelineEntry[] | undefined,
  observed: ObservedGoals | undefined,
): { readonly goals: readonly MatchGoal[]; readonly missing: number } {
  // After n goals in all there is only one n-th goal, so the total identifies it.
  const byTotal = new Map<number, MatchGoal>()
  for (const goal of observed?.matchId === match.id ? observed.goals : []) {
    byTotal.set(goal.red + goal.blue, goal)
  }
  for (const goal of goalsFromTimeline(timeline ?? [])) byTotal.set(goal.red + goal.blue, goal)

  const goals = [...byTotal.values()].sort((left, right) => left.red + left.blue - right.red - right.blue)
  const total = scoreOf(match, 'RED') + scoreOf(match, 'BLUE')
  return { goals, missing: Math.max(0, total - goals.length) }
}
