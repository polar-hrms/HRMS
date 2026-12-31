#!/usr/bin/env node
/**
 * Rebuilds the POLAR HRMS lockup with a transparent background.
 *
 * The legacy flattened logo was matted onto an opaque navy plate. This
 * script un-mattes that plate so the artwork can be placed on any background.
 * It refuses to overwrite the shipped Polar horizontal lockups; rebuild those
 * from the Polar master with the brand asset pipeline instead.
 *
 * Two variants are produced because the wordmark itself is white:
 *   original  keeps the artwork colours - use on navy / dark surfaces
 *   on-light  recolours the neutral wordmark to brand navy - use on white
 *
 * Usage:
 *   node scripts/make-transparent-logo.mjs <src> <dest> [--mode original|on-light]
 */

import { readFileSync, writeFileSync } from 'node:fs'
import { deflateSync, inflateSync } from 'node:zlib'

const BRAND_NAVY = [1, 61, 148]

/** Decodes an 8-bit non-interlaced PNG (colour types 2 and 6) to RGBA. */
function decodePng(buffer) {
  const width = buffer.readUInt32BE(16)
  const height = buffer.readUInt32BE(20)
  const bitDepth = buffer[24]
  const colorType = buffer[25]
  if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6)) {
    throw new Error(`Unsupported PNG: bit depth ${bitDepth}, colour type ${colorType}`)
  }

  const bytesPerPixel = colorType === 6 ? 4 : 3
  const chunks = []
  for (let offset = 8; offset < buffer.length; ) {
    const length = buffer.readUInt32BE(offset)
    const type = buffer.toString('ascii', offset + 4, offset + 8)
    if (type === 'IDAT') chunks.push(buffer.subarray(offset + 8, offset + 8 + length))
    offset += 12 + length
  }

  const raw = inflateSync(Buffer.concat(chunks))
  const stride = width * bytesPerPixel
  const pixels = Buffer.alloc(width * height * 4)
  let previous = Buffer.alloc(stride)
  let cursor = 0

  for (let y = 0; y < height; y += 1) {
    const filter = raw[cursor]
    cursor += 1
    const line = raw.subarray(cursor, cursor + stride)
    cursor += stride
    const current = Buffer.alloc(stride)

    for (let x = 0; x < stride; x += 1) {
      const raw0 = line[x]
      const left = x >= bytesPerPixel ? current[x - bytesPerPixel] : 0
      const up = previous[x]
      const upLeft = x >= bytesPerPixel ? previous[x - bytesPerPixel] : 0
      let value
      if (filter === 0) value = raw0
      else if (filter === 1) value = raw0 + left
      else if (filter === 2) value = raw0 + up
      else if (filter === 3) value = raw0 + ((left + up) >> 1)
      else {
        const estimate = left + up - upLeft
        const dLeft = Math.abs(estimate - left)
        const dUp = Math.abs(estimate - up)
        const dUpLeft = Math.abs(estimate - upLeft)
        value = raw0 + (dLeft <= dUp && dLeft <= dUpLeft ? left : dUp <= dUpLeft ? up : upLeft)
      }
      current[x] = value & 0xff
    }

    for (let x = 0; x < width; x += 1) {
      const source = x * bytesPerPixel
      const target = (y * width + x) * 4
      pixels[target] = current[source]
      pixels[target + 1] = current[source + 1]
      pixels[target + 2] = current[source + 2]
      pixels[target + 3] = bytesPerPixel === 4 ? current[source + 3] : 255
    }
    previous = current
  }

  return { width, height, pixels }
}

const CRC_TABLE = (() => {
  const table = new Uint32Array(256)
  for (let n = 0; n < 256; n += 1) {
    let c = n
    for (let k = 0; k < 8; k += 1) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    table[n] = c >>> 0
  }
  return table
})()

function crc32(buffer) {
  let crc = 0xffffffff
  for (const byte of buffer) crc = CRC_TABLE[(crc ^ byte) & 0xff] ^ (crc >>> 8)
  return (crc ^ 0xffffffff) >>> 0
}

function chunk(type, data) {
  const length = Buffer.alloc(4)
  length.writeUInt32BE(data.length)
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data])
  const crc = Buffer.alloc(4)
  crc.writeUInt32BE(crc32(body))
  return Buffer.concat([length, body, crc])
}

/** Encodes RGBA pixels as a PNG with per-row filter 0. */
function encodePng({ width, height, pixels }) {
  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header[8] = 8
  header[9] = 6

  const stride = width * 4
  const raw = Buffer.alloc((stride + 1) * height)
  for (let y = 0; y < height; y += 1) {
    raw[y * (stride + 1)] = 0
    pixels.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride)
  }

  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

const clamp = (value, min = 0, max = 255) => Math.min(max, Math.max(min, value))
const luminance = (r, g, b) => 0.2126 * r + 0.7152 * g + 0.0722 * b

/** Samples the corner colour, which is the flattened navy plate. */
function sampleBackdrop({ width, height, pixels }) {
  const points = [
    [1, 1],
    [width - 2, 1],
    [1, height - 2],
    [width - 2, height - 2],
  ]
  const sum = [0, 0, 0]
  for (const [x, y] of points) {
    const i = (y * width + x) * 4
    sum[0] += pixels[i]
    sum[1] += pixels[i + 1]
    sum[2] += pixels[i + 2]
  }
  return sum.map((value) => Math.round(value / points.length))
}

function removeBackdrop(image, mode) {
  const backdrop = sampleBackdrop(image)
  const backdropLuminance = luminance(...backdrop)
  const { width, height, pixels } = image
  const output = Buffer.alloc(pixels.length)

  for (let i = 0; i < pixels.length; i += 4) {
    const r = pixels[i]
    const g = pixels[i + 1]
    const b = pixels[i + 2]

    const distance = Math.hypot(r - backdrop[0], g - backdrop[1], b - backdrop[2])
    const coverage = clamp((distance - 4) / 32, 0, 1)

    if (coverage <= 0) continue

    // Un-matt against the navy plate: pixel = coverage * ink + (1 - coverage) * navy
    const ink = [
      clamp((r - (1 - coverage) * backdrop[0]) / coverage),
      clamp((g - (1 - coverage) * backdrop[1]) / coverage),
      clamp((b - (1 - coverage) * backdrop[2]) / coverage),
    ]
    const inkSaturation = Math.max(...ink) - Math.min(...ink)

    let color = ink
    let alpha = coverage

    if (mode === 'on-light' && inkSaturation <= 36) {
      // Neutral artwork (the white wordmark and grey subtitle) must become dark
      // ink to survive on white; coverage follows its brightness in the original.
      const originalLuminance = luminance(r, g, b)
      alpha = clamp((originalLuminance - backdropLuminance) / (255 - backdropLuminance), 0, 1)
      color = BRAND_NAVY
    }

    output[i] = color[0]
    output[i + 1] = color[1]
    output[i + 2] = color[2]
    output[i + 3] = Math.round(alpha * 255)
  }

  return { width, height, pixels: output }
}

export { decodePng, encodePng, removeBackdrop }

if (process.argv[1]?.endsWith('make-transparent-logo.mjs')) {
  const [source, destination, ...flags] = process.argv.slice(2)
  if (!source || !destination) {
    console.error(
      'Usage: node scripts/make-transparent-logo.mjs <src> <dest> [--mode original|on-light]'
    )
    process.exit(1)
  }

  // Never overwrite the shipped Polar horizontal lockups with un-matted old art.
  const protectedOutputs = new Set([
    'polar-hrms-logo-on-light.png',
    'polar-hrms-logo-transparent.png',
    'polar-hrms-logo-transparent-1.png',
  ])
  const destinationName = destination.replace(/\\/g, '/').split('/').pop() ?? ''
  if (protectedOutputs.has(destinationName) && !flags.includes('--force')) {
    console.error(
      `Refusing to overwrite shipped Polar logo ${destinationName}. ` +
        'Rebuild the 962x226 lockups from the Polar master instead, or pass --force to override.'
    )
    process.exit(1)
  }

  const modeIndex = flags.indexOf('--mode')
  const mode = modeIndex === -1 ? 'original' : flags[modeIndex + 1]
  if (mode !== 'original' && mode !== 'on-light') {
    console.error(`Unknown mode: ${mode}`)
    process.exit(1)
  }

  const image = decodePng(readFileSync(source))
  const transparent = removeBackdrop(image, mode)
  writeFileSync(destination, encodePng(transparent))

  const kept = transparent.pixels
    .filter((_, index) => index % 4 === 3)
    .filter((alpha) => alpha > 0).length
  console.log(
    `${destination}: ${image.width}x${image.height}, mode=${mode}, ` +
      `${((kept / (image.width * image.height)) * 100).toFixed(1)}% pixels kept`
  )
}
