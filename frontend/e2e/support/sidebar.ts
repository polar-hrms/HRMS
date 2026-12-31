import { expect, type Page } from '@playwright/test'

/**
 * Navigate through the collapsible sidebar.
 *
 * Groups are collapsed by default and their links carry the `inert` attribute
 * until the group is expanded, so a direct click would wait forever on
 * "element is inert". Expand the owning group first, then click the link.
 */
export async function navigateSidebar(page: Page, name: string, exact = true) {
  const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
  const link = sidebar.getByRole('link', { name, exact })
  await expect(link).toHaveCount(1)

  const groupId = await link.evaluate(
    (element) => element.closest('[id^="sidebar-group-"]')?.id ?? null
  )
  if (groupId) {
    const group = sidebar.locator(`[id="${groupId}"]`)
    if ((await group.getAttribute('inert')) !== null) {
      await sidebar.locator(`button[aria-controls="${groupId}"]`).click()
      await expect(group).not.toHaveAttribute('inert')
    }
  }

  await link.click()
}
