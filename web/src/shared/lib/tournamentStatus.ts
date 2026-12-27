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
