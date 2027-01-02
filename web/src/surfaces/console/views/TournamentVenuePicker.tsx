export interface TournamentVenueOption {
  readonly id: string
  readonly name: string
  readonly city?: string
}

export function TournamentVenuePicker({
  venues,
  value,
  message,
  className = '',
  onChange,
}: {
  venues: readonly TournamentVenueOption[]
  value: readonly string[]
  message?: string
  className?: string
  onChange(venueIds: readonly string[]): void
}) {
  return (
    <fieldset className={`cg-field ${className}`.trim()}>
      <legend className="cg-field-label mb-2">Locali del torneo</legend>
      {message ? (
        <p className="text-sm text-[var(--cg-color-label-secondary)]">{message}</p>
      ) : (
        <div className="grid gap-2 sm:grid-cols-2">
          {venues.map((venue) => (
            <label key={venue.id} className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={value.includes(venue.id)}
                onChange={(event) => onChange(
                  event.target.checked
                    ? [...value, venue.id]
                    : value.filter((venueId) => venueId !== venue.id),
                )}
              />
              <span>
                {venue.name}
                {venue.city && (
                  <span className="text-[var(--cg-color-label-secondary)]">{` · ${venue.city}`}</span>
                )}
              </span>
            </label>
          ))}
        </div>
      )}
    </fieldset>
  )
}
