import { Link, useSearchParams } from 'react-router'

export function AttractView() {
  const [searchParams] = useSearchParams()
  const venueId = searchParams.get('venueId')
  const search = venueId ? `?venueId=${encodeURIComponent(venueId)}` : ''

  return (
    <section className="cg-attract">
      <h1>Inquadra il QR del tavolo</h1>
      <p>Sul telefono segui la partita di quel tavolo.</p>
      <div className="flex flex-wrap gap-3">
        <Link to={`/leaderboard${search}`} className="cg-button cg-button-primary">Classifica</Link>
        <Link to={`/tournaments${search}`} className="cg-button cg-button-secondary">Tornei</Link>
        <Link to={`/statistics${search}`} className="cg-button cg-button-secondary">Statistiche</Link>
      </div>
    </section>
  )
}
