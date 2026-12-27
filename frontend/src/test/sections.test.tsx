import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'

import { Panel } from '@/components/ui-kit'
import { PageTitle, SectionPlace, SectionTabs } from '@/lib/sections'

const page = <><p>Main choice</p><SectionPlace /><Panel title="Offers"><Panel title="Inside">One offer</Panel></Panel><Panel title="Loans">No loans</Panel></>

it('shows one titled panel at a time on a phone, in the order of the page', async () => {
  vi.stubGlobal('scrollTo', vi.fn()); Element.prototype.scrollIntoView = vi.fn()
  const u = userEvent.setup(), title = vi.fn()
  render(<SectionTabs onTitle={title}><PageTitle>Market</PageTitle>{page}</SectionTabs>)
  expect(title).toHaveBeenCalledWith('Market')
  expect(screen.getAllByRole('tab').map(t => t.textContent)).toEqual(['Offers', 'Loans'])
  expect(screen.getByText('Main choice').compareDocumentPosition(screen.getByRole('tablist')) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  expect(screen.getByText('One offer')).toBeVisible(); expect(screen.getByText('No loans')).not.toBeVisible()
  await u.click(screen.getByRole('tab', { name: 'Loans' }))
  expect(screen.getByText('No loans')).toBeVisible(); expect(screen.getByText('One offer')).not.toBeVisible()
})

it('opens on the panel that matters most', () => {
  render(<SectionTabs onTitle={vi.fn()}><Panel title="August">Old</Panel><Panel title="September" first>Now</Panel></SectionTabs>)
  expect(screen.getByText('Now')).toBeVisible(); expect(screen.getByText('Old')).not.toBeVisible()
})

it('leaves every panel in place on a computer', () => {
  render(page)
  expect(screen.queryByRole('tab')).toBeNull(); expect(screen.getByText('One offer')).toBeVisible(); expect(screen.getByText('No loans')).toBeVisible()
})
