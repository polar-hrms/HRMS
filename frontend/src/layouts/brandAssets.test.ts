/// <reference types="node" />
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const here = dirname(fileURLToPath(import.meta.url))
const frontendRoot = resolve(here, '../..')
const repoRoot = resolve(frontendRoot, '..')
const designSystem = readFileSync(resolve(repoRoot, 'docs/DESIGN_SYSTEM.md'), 'utf8')
const section2Start = designSystem.indexOf('# 2. BRAND IDENTITY')
const section2End = designSystem.indexOf('# 3. DESIGN TOKENS')
const section2 = designSystem.slice(section2Start, section2End)

function walk(dir: string, files: string[] = []): string[] {
  for (const entry of readdirSync(dir)) {
    if (entry === 'node_modules' || entry === 'dist') {
      continue
    }
    const path = join(dir, entry)
    if (statSync(path).isDirectory()) {
      walk(path, files)
    } else if (/\.(tsx?|jsx?|html|webmanifest|css)$/.test(entry)) {
      files.push(path)
    }
  }
  return files
}

function referencedBrandAssets(): string[] {
  const files = [
    ...walk(resolve(frontendRoot, 'src')),
    ...walk(resolve(frontendRoot, 'public')),
    resolve(frontendRoot, 'index.html'),
  ]
  const names = new Set<string>()
  for (const file of files) {
    const content = readFileSync(file, 'utf8')
    for (const match of content.matchAll(/\/brand\/([A-Za-z0-9._-]+)/g)) {
      names.add(match[1]!)
    }
  }
  return [...names].sort()
}

describe('brand assets', () => {
  it('documents every referenced /brand asset in DESIGN_SYSTEM section 2 and ships each file', () => {
    const assets = referencedBrandAssets()
    expect(assets.length).toBeGreaterThan(0)
    for (const asset of assets) {
      expect(section2, `DESIGN_SYSTEM section 2 must document ${asset}`).toContain(asset)
      expect(
        existsSync(resolve(frontendRoot, 'public/brand', asset)),
        `frontend/public/brand/${asset} must exist`,
      ).toBe(true)
    }
  })
})
