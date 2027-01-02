function problemDetail(error: unknown): string | undefined {
  if (
    typeof error !== 'object' ||
    error === null ||
    !('detail' in error) ||
    typeof error.detail !== 'string'
  ) {
    return undefined
  }
  const detail = error.detail.trim()
  return detail.length > 0 ? detail : undefined
}

export function apiError(operation: string, status: number, error: unknown): Error {
  const detail = problemDetail(error)
  return new Error(
    `${operation} (HTTP ${status})${detail === undefined ? '' : `: ${detail}`}`,
  )
}
