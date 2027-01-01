/** The status of a table as shown to people. */
export const TABLE_STATUS_LABELS = {
  FREE: 'Libero',
  OCCUPIED: 'Occupato',
  OFFLINE: 'Offline',
  MAINTENANCE: 'Manutenzione',
} as const

export const TABLE_STATUS_TONES = {
  FREE: 'success',
  OCCUPIED: 'blue',
  OFFLINE: 'warning',
  MAINTENANCE: 'warning',
} as const
