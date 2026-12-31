import { test, expect, type Locator, type Page } from '@playwright/test'

const demoPassword = () => process.env.DEMO_ADMIN_PASSWORD ?? ''

async function loginAsDemoAdmin(page: Page) {
  await page.goto('/login')
  await page.getByLabel('Email').fill('asha.rao@polar.org')
  await page.locator('#password').fill(demoPassword())
  await page.getByRole('button', { name: 'Sign In' }).click()
  await page.waitForURL(/\/dashboard(\/|$)/, { timeout: 30000 })
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 15000 })
}

async function expectVisibleFocusRings(controls: Locator, minimum: number) {
  const total = await controls.count()
  let checked = 0
  for (let index = 0; index < total; index += 1) {
    const control = controls.nth(index)
    if (!(await control.isVisible())) {
      continue
    }
    const result = await control.evaluate((element) => {
      const focusable = element as HTMLElement
      focusable.focus()
      if (document.activeElement !== focusable) {
        return null
      }
      const style = getComputedStyle(focusable)
      return {
        label: focusable.getAttribute('aria-label') ?? focusable.textContent?.trim() ?? 'control',
        outlineStyle: style.outlineStyle,
        outlineWidth: parseFloat(style.outlineWidth),
      }
    })
    if (!result) {
      continue
    }
    expect(result.outlineStyle, `${result.label} outline style`).not.toBe('none')
    expect(result.outlineWidth, `${result.label} outline width`).toBeGreaterThan(0)
    checked += 1
  }
  expect(checked).toBeGreaterThanOrEqual(minimum)
}

test.describe('Sidebar audit behaviour', () => {
  test.beforeEach(async ({ page }) => {
    test.skip(!demoPassword(), 'DEMO_ADMIN_PASSWORD is required for the sidebar audit checks')
    await page.setViewportSize({ width: 1280, height: 800 })
    await loginAsDemoAdmin(page)
  })

  test('keeps the shell usable without horizontal overflow at 768px', async ({ page }) => {
    await page.setViewportSize({ width: 768, height: 1024 })
    await expect(page.locator('aside[aria-label="Primary sidebar"]')).toBeHidden()

    const openButton = page.getByRole('button', { name: 'Open navigation' })
    await expect(openButton).toBeVisible()
    const overflow = await page.evaluate(() => ({
      scrollWidth: document.documentElement.scrollWidth,
      clientWidth: document.documentElement.clientWidth,
    }))
    expect(overflow.scrollWidth).toBeLessThanOrEqual(overflow.clientWidth)

    await openButton.click()
    const drawer = page.getByRole('dialog', { name: 'Main navigation' })
    await expect(drawer).toBeVisible()
    await expect(drawer.getByRole('link', { name: 'Dashboard', exact: true })).toBeVisible()
    const truncatedDrawerTitles = await drawer.evaluate((element) =>
      Array.from(element.querySelectorAll('button[aria-controls^="sidebar-group-"]'))
        .map((button) => {
          const span = button.querySelector('span.flex-1') as HTMLElement | null
          if (!span) {
            return { label: button.textContent?.trim() ?? 'group', truncated: true }
          }
          return {
            label: span.textContent?.trim() ?? 'group',
            truncated: span.scrollWidth > span.clientWidth,
          }
        })
        .filter((entry) => entry.truncated),
    )
    expect(truncatedDrawerTitles).toEqual([])

    await page.keyboard.press('Escape')
    await expect(drawer).toBeHidden()
    await expect(openButton).toBeFocused()
  })

  test('shows visible focus rings on expanded, collapsed and flyout sidebar controls', async ({
    page,
  }) => {
    const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
    // Keyboard modality makes :focus-visible match the controls we focus.
    await page.keyboard.press('Tab')

    await expectVisibleFocusRings(sidebar.locator('a[href], button'), 4)

    const firstGroupTrigger = sidebar.locator('button[aria-controls^="sidebar-group-"]').first()
    const groupId = await firstGroupTrigger.getAttribute('aria-controls')
    await firstGroupTrigger.click()
    await expect(sidebar.locator(`#${groupId}`)).not.toHaveAttribute('inert')
    // Restore keyboard modality after the mouse click, then check the links.
    await page.keyboard.press('Tab')
    await expectVisibleFocusRings(sidebar.locator(`#${groupId} a[href]`), 1)

    await page.getByRole('button', { name: 'Collapse sidebar' }).click()
    await expect(page.getByRole('button', { name: 'Expand sidebar' })).toBeVisible()
    await page.keyboard.press('Tab')
    await expectVisibleFocusRings(sidebar.locator('a[href], button'), 3)

    const flyoutTrigger = sidebar.locator('[data-flyout-trigger]').first()
    await flyoutTrigger.focus()
    await page.keyboard.press('ArrowDown')
    const flyout = page.locator('[data-sidebar-flyout]')
    await expect(flyout).toBeVisible()
    await expectVisibleFocusRings(flyout.locator('a[href]'), 1)
  })

  test('traps Tab inside the collapsed flyout and restores focus on Escape', async ({ page }) => {
    await page.getByRole('button', { name: 'Collapse sidebar' }).click()
    const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
    const trigger = sidebar.locator('[data-flyout-trigger]').first()
    await trigger.focus()
    await page.keyboard.press('ArrowDown')

    const flyout = page.locator('[data-sidebar-flyout]')
    await expect(flyout).toBeVisible()
    const links = flyout.locator('a[href]')
    const linkCount = await links.count()
    expect(linkCount).toBeGreaterThanOrEqual(2)
    await expect(links.first()).toBeFocused()

    await page.keyboard.press('Shift+Tab')
    await expect(links.last()).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(links.first()).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(links.nth(1)).toBeFocused()

    await page.keyboard.press('Escape')
    await expect(flyout).toBeHidden()
    await expect(trigger).toBeFocused()
  })

  test('keeps 256px expanded and 80px collapsed widths and untruncated group titles at 1024, 1280 and 1440', async ({
    page,
  }) => {
    const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
    const sidebarWidth = async () =>
      Math.round((await sidebar.boundingBox())?.width ?? 0)

    for (const width of [1024, 1280, 1440]) {
      await page.setViewportSize({ width, height: 900 })
      await expect(sidebar).toBeVisible()
      await expect.poll(sidebarWidth).toBe(256)

      const truncated = await sidebar.evaluate((element) =>
        Array.from(element.querySelectorAll('button[aria-controls^="sidebar-group-"]'))
          .map((button) => {
            const span = button.querySelector('span.flex-1') as HTMLElement | null
            if (!span) {
              return { label: button.textContent?.trim() ?? 'group', truncated: true }
            }
            return {
              label: span.textContent?.trim() ?? 'group',
              truncated: span.scrollWidth > span.clientWidth,
            }
          })
          .filter((entry) => entry.truncated),
      )
      expect(truncated, `truncated group titles at ${width}px`).toEqual([])

      await page.getByRole('button', { name: 'Collapse sidebar' }).click()
      await expect(page.getByRole('button', { name: 'Expand sidebar' })).toBeVisible()
      await expect.poll(sidebarWidth).toBe(80)
      await page.getByRole('button', { name: 'Expand sidebar' }).click()
      await expect.poll(sidebarWidth).toBe(256)
    }
  })

  test('keeps the longest collapsed flyout inside a 720px viewport and scrolls to every item', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1280, height: 720 })
    await page.getByRole('button', { name: 'Collapse sidebar' }).click()
    const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
    await sidebar.getByRole('button', { name: 'Time & Attendance', exact: true }).click()

    const flyout = page.locator('[data-sidebar-flyout]')
    await expect(flyout).toBeVisible()
    const metrics = await flyout.evaluate((element) => {
      const rect = element.getBoundingClientRect()
      return {
        top: rect.top,
        bottom: rect.bottom,
        left: rect.left,
        right: rect.right,
        scrollHeight: element.scrollHeight,
        clientHeight: element.clientHeight,
        overflowY: getComputedStyle(element).overflowY,
        itemCount: element.querySelectorAll('a[href]').length,
      }
    })
    expect(metrics.itemCount).toBe(11)
    expect(metrics.top).toBeGreaterThanOrEqual(0)
    expect(metrics.bottom).toBeLessThanOrEqual(720)
    expect(metrics.left).toBeGreaterThanOrEqual(0)
    expect(metrics.right).toBeLessThanOrEqual(1280)
    expect(metrics.overflowY).toBe('auto')

    const lastLink = flyout.locator('a[href]').last()
    await expect(lastLink).toHaveText(/Missing Punches/)
    await lastLink.scrollIntoViewIfNeeded()
    const lastBox = await lastLink.boundingBox()
    const flyoutBox = await flyout.boundingBox()
    expect(lastBox).not.toBeNull()
    expect(flyoutBox).not.toBeNull()
    expect(lastBox!.y).toBeGreaterThanOrEqual(flyoutBox!.y)
    expect(lastBox!.y + lastBox!.height).toBeLessThanOrEqual(
      flyoutBox!.y + flyoutBox!.height + 1,
    )
  })

  test('announces approval counts in a polite live region', async ({ page }) => {
    const liveRegion = page.locator('aside [aria-live="polite"]')
    await expect(liveRegion).toHaveCount(1)
    expect((await liveRegion.textContent())?.trim()).toMatch(/pending/i)
  })

  test('honours reduced motion for sidebar transitions', async ({ page }) => {
    const normalContent = await page.evaluate(() => {
      const aside = document.querySelector('aside[aria-label="Primary sidebar"]') as HTMLElement
      const content = aside.nextElementSibling?.nextElementSibling as HTMLElement
      const style = getComputedStyle(content)
      return { property: style.transitionProperty, duration: style.transitionDuration }
    })
    expect(normalContent.property).toBe('all')
    expect(parseFloat(normalContent.duration)).toBeGreaterThan(0.1)

    await page.emulateMedia({ reducedMotion: 'reduce' })

    const styles = await page.evaluate(() => {
      const aside = document.querySelector('aside[aria-label="Primary sidebar"]') as HTMLElement
      const group = aside.querySelector('#sidebar-group-workspace') as HTMLElement
      const content = aside.nextElementSibling?.nextElementSibling as HTMLElement
      return [aside, group, content].map((element) => {
        const style = getComputedStyle(element)
        return {
          label: element.getAttribute('aria-label') || element.id || 'content wrapper',
          property: style.transitionProperty,
          duration: style.transitionDuration,
        }
      })
    })

    for (const style of styles) {
      const durations = style.duration.split(',').map((value) => parseFloat(value))
      // The app resets transition-duration to 0.01ms under reduced motion.
      const disabled =
        style.property === 'none' || durations.every((duration) => duration <= 0.001)
      expect(disabled, `${style.label}: property=${style.property} duration=${style.duration}`).toBe(
        true
      )
    }
  })
})
