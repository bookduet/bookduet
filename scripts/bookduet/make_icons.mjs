// Makes every icon of the website and the app from docs/bookduet/logo.png: `node scripts/bookduet/make_icons.mjs`.
// After a change of the logo, raise the `?v=` of the icons in client/index.html: browsers keep them by their address.
import { writeFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const sharp = createRequire(resolve(root, 'server/package.json'))('sharp')

const SIZE = 512
// The box around the book, its shadow and the bars above it.
const BOOK = { left: 45, right: 467, top: 130, bottom: 375 }
const PAGES = { left: 32, right: 480, top: 165, bottom: 385 }

const { data: logo } = await sharp(resolve(root, 'docs/bookduet/logo.png')).removeAlpha().raw().toBuffer({ resolveWithObject: true })

const png = (pixels, side, channels) => sharp(pixels, { raw: { width: side, height: side, channels } })
// The background around the logo is worked out in squares of this many pixels.
const CELL = 4
const between = (value, low, high) => Math.min(high, Math.max(low, value))

/** How far a point of the logo is inside a square with round corners that starts at `edge`, in pixels. */
function depth(x, y, edge, corner) {
  const middle = (SIZE - 1) / 2
  const straight = middle - edge - corner
  const dx = Math.abs(x - middle) - straight
  const dy = Math.abs(y - middle) - straight
  return corner - Math.hypot(Math.max(dx, 0), Math.max(dy, 0)) - Math.min(Math.max(dx, dy), 0)
}

/** What a background that goes evenly from one colour to another is made of, at a point from -1 to 1 both ways. */
const terms = (u, v) => [1, u, v]

/** The numbers that make `terms` come closest to the logo's own background, for each colour. */
function fitBackground() {
  const count = terms(0, 0).length
  const rows = Array.from({ length: count }, () => new Float64Array(count + 3))
  for (let y = 0; y < SIZE; y += 2) {
    for (let x = 0; x < SIZE; x += 2) {
      const onBook = x >= BOOK.left && x < BOOK.right && y >= BOOK.top && y < BOOK.bottom
      if (onBook || depth(x, y, 24, 160) < 0) continue
      const at = terms((x / SIZE) * 2 - 1, (y / SIZE) * 2 - 1)
      for (let i = 0; i < count; i++) {
        for (let j = 0; j < count; j++) rows[i][j] += at[i] * at[j]
        for (let c = 0; c < 3; c++) rows[i][count + c] += at[i] * logo[(y * SIZE + x) * 3 + c]
      }
    }
  }
  for (let i = 0; i < count; i++) {
    const best = rows.slice(i).reduce((most, row) => (Math.abs(row[i]) > Math.abs(most[i]) ? row : most))
    rows.splice(rows.indexOf(best), 1)
    rows.splice(i, 0, best)
    for (const row of rows) {
      if (row === best) continue
      const times = row[i] / best[i]
      for (let j = i; j < count + 3; j++) row[j] -= times * best[j]
    }
  }
  return [0, 1, 2].map((c) => rows.map((row, i) => row[count + c] / row[i]))
}

const background = fitBackground()
const soft = await png(logo, SIZE, 3).blur(4).raw().toBuffer()

/** The even background at a point of the logo or past it, where it keeps the colour it had at the edge. */
function even(x, y) {
  const at = terms(...[x, y].map((value) => Math.tanh((value / SIZE) * 2 - 1)))
  return background.map((colour) => colour.reduce((sum, times, i) => sum + times * at[i], 0))
}

/** How far a point is inside the part to keep, which leaves out the light along the rim but none of the book. */
const kept = (x, y) =>
  Math.max(depth(x, y, 44, 150), Math.min(x - PAGES.left, PAGES.right - x, y - PAGES.top, PAGES.bottom - y))

/**
 * The logo without its rim and corners, on a square of `side` logo pixels: what is around it goes evenly from the
 * logo's own colours to those of the even background at the edges of the square.
 */
async function fullBleed(side) {
  const offset = Math.round((side - SIZE) / 2)
  const cells = Math.ceil(side / CELL)
  const around = new Float32Array(cells * cells * 3)
  const free = []
  for (let row = 0; row < cells; row++) {
    for (let column = 0; column < cells; column++) {
      const [x, y] = [column, row].map((cell) => Math.round((cell + 0.5) * CELL) - offset)
      const onLogo = kept(x, y) > 6
      around.set(onLogo ? soft.subarray((y * SIZE + x) * 3, (y * SIZE + x) * 3 + 3) : even(x, y), (row * cells + column) * 3)
      const atEdge = row === 0 || column === 0 || row === cells - 1 || column === cells - 1
      if (!onLogo && !atEdge) free.push(row * cells + column)
    }
  }
  // Each point between the logo and the edges becomes the mean of its neighbours, over and over.
  for (let round = 0; round < 1500; round++) {
    for (const at of free) {
      for (let c = at * 3; c < at * 3 + 3; c++) {
        const mean = (around[c - 3] + around[c + 3] + around[c - cells * 3] + around[c + cells * 3]) / 4
        around[c] += 1.9 * (mean - around[c])
      }
    }
  }
  const picture = await png(Buffer.from(around.map((value) => between(Math.round(value), 0, 255))), cells, 3)
    .resize(cells * CELL, cells * CELL, { kernel: 'cubic' })
    .extract({ left: 0, top: 0, width: side, height: side })
    .blur(6)
    .raw()
    .toBuffer()
  for (let y = 0; y < SIZE; y++) {
    for (let x = 0; x < SIZE; x++) {
      const [toX, toY] = [x + offset, y + offset]
      const own = between(kept(x, y) / 16, 0, 1)
      if (!own || toX < 0 || toY < 0 || toX >= side || toY >= side) continue
      for (let c = 0; c < 3; c++) {
        const at = (toY * side + toX) * 3 + c
        picture[at] = Math.round(own * logo[(y * SIZE + x) * 3 + c] + (1 - own) * picture[at])
      }
    }
  }
  return png(picture, side, 3)
}

/** The logo as it is, with nothing where its black corners are. */
function tile() {
  const pixels = Buffer.alloc(SIZE * SIZE * 4)
  for (let at = 0; at < SIZE * SIZE; at++) {
    logo.copy(pixels, at * 4, at * 3, at * 3 + 3)
    pixels[at * 4 + 3] = Math.round(255 * between(depth(at % SIZE, Math.floor(at / SIZE), 5.5, 127), 0, 1))
  }
  return png(pixels, SIZE, 4)
}

/** An .ico that holds one PNG. */
function ico(picture, side) {
  const head = Buffer.alloc(22)
  head.writeUInt16LE(1, 2)
  head.writeUInt16LE(1, 4)
  head.writeUInt8(side, 6)
  head.writeUInt8(side, 7)
  head.writeUInt16LE(1, 10)
  head.writeUInt16LE(32, 12)
  head.writeUInt32LE(picture.length, 14)
  head.writeUInt32LE(head.length, 18)
  return Buffer.concat([head, picture])
}

const site = resolve(root, 'client/public')
// Part of the build, unlike those in public/: a new picture never hides behind a kept copy of the old one.
const brand = resolve(root, 'client/src/bookduet/brand')
const app = resolve(root, 'android/bookduet')

const small = async (picture, side) => sharp(await picture.clone().png().toBuffer()).resize(side, side).png(side < 100 ? { compressionLevel: 9 } : { palette: true, quality: 95, effort: 10 })

const logoTile = tile()
for (const side of [64, 192, 512]) await (await small(logoTile, side)).toFile(resolve(site, `pwa-${side}x${side}.png`))
await writeFile(resolve(site, 'favicon.ico'), ico(await (await small(logoTile, 48)).toBuffer(), 48))
await (await small(logoTile, 96)).webp({ quality: 92 }).toFile(resolve(brand, 'logo.webp'))
// Phones cut these to a shape of their own: the book stays inside the middle that every shape keeps.
await (await small(await fullBleed(SIZE), 180)).toFile(resolve(site, 'apple-touch-icon-180x180.png'))
await (await small(await fullBleed(580), 512)).toFile(resolve(site, 'maskable-icon-512x512.png'))
// Android shows the middle 72 of 108 dp.
const icon = await (await small(await fullBleed(770), 432)).toBuffer()
await sharp(icon).webp({ quality: 92 }).toFile(resolve(app, 'app/src/main/res/drawable-nodpi/launcher_picture.webp'))
await (await small(logoTile, 288)).webp({ quality: 92 }).toFile(resolve(app, 'ui/src/main/res/drawable-nodpi/logo.webp'))
// The website's sign-in page.
await sharp(await (await fullBleed(1024)).png().toBuffer()).webp({ quality: 88 }).toFile(resolve(brand, 'sign-in.webp'))
