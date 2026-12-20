import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { VenueConfigAlert } from './VenueConfigAlert'

describe('problem with config.json on the page', () => {
  it('shows every problem, so the staff sees it without the developer tools', () => {
    render(<VenueConfigAlert problems={['./config.json must have a "venueId"']} />)

    const alert = screen.getByRole('alert')
    expect(alert).toHaveTextContent('Configurazione del locale da controllare.')
    expect(alert).toHaveTextContent('./config.json must have a "venueId"')
    expect(alert).toHaveTextContent('config.json sull’hub')
  })

  it('shows nothing when the configuration is fine', () => {
    const { container } = render(<VenueConfigAlert problems={[]} />)

    expect(container).toBeEmptyDOMElement()
  })
})
