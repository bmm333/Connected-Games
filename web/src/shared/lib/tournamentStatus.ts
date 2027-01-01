/** The status of a tournament as shown to people. */
export const TOURNAMENT_STATUS_LABELS = {
  DRAFT: 'Bozza',
  REGISTRATION_OPEN: 'Iscrizioni aperte',
  IN_PROGRESS: 'In corso',
  COMPLETED: 'Concluso',
  CANCELLED: 'Annullato',
} as const

/** The status of a match of a tournament. */
export const TOURNAMENT_MATCH_STATUS_LABELS = {
  PENDING: 'In attesa',
  READY: 'Da giocare',
  COMPLETED: 'Conclusa',
} as const

/** The score of a tournament match. A bye is stored as a win with 0–0, but nobody played it. */
export function tournamentResultText({ source, redScore, blueScore }: {
  readonly source: string
  readonly redScore: number
  readonly blueScore: number
}): string {
  return source === 'BYE' ? 'Passa il turno' : `${redScore} – ${blueScore}`
}
