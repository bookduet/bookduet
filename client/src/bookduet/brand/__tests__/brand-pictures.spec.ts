import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import BrandMark from '../BrandMark.vue'
import BrandWordmark from '../BrandWordmark.vue'
import SignInPicture from '../SignInPicture.vue'
import { WORDMARK } from '../wordmark'

const root = process.cwd()

describe('the logo', () => {
  it('has the asked size and says nothing to a screen reader', () => {
    const image = mount(BrandMark, { props: { size: 28 } }).get('img')

    expect(image.attributes()).toMatchObject({ width: '28', height: '28', alt: '' })
    expect(existsSync(resolve(root, `public${image.attributes('src')}`))).toBe(true)
  })

  it('keeps its pictures for when the server is away', () => {
    const [, kept] = /globPatterns: \['\*\*\/\*\.\{([\w,]+)\}'\]/.exec(readFileSync(resolve(root, 'vite.config.ts'), 'utf8'))!

    expect(kept!.split(',')).toEqual(expect.arrayContaining(['png', 'webp', 'ico']))
  })

  it('has every file that the page and the installed app ask for', () => {
    const page = readFileSync(resolve(root, 'index.html'), 'utf8')
    const config = readFileSync(resolve(root, 'vite.config.ts'), 'utf8')
    const linked = [...page.matchAll(/rel="(?:icon|apple-touch-icon)" href="\/([^"]+)"/g), ...config.matchAll(/'([\w-]+\.(?:png|ico|svg|webp))'/g)]
    const files = [...new Set(linked.map(([, file]) => file!))]

    expect(files).toContain('favicon.ico')
    expect(files.filter((file) => !existsSync(resolve(root, 'public', file)))).toEqual([])
  })
})

describe('the name', () => {
  it('keeps its proportions, in the colour of the text and of the theme', () => {
    const svg = mount(BrandWordmark, { props: { height: 20 } }).get('svg')

    expect(Number(svg.attributes('width')) / 20).toBeCloseTo(WORDMARK.width / WORDMARK.height, 1)
    expect(svg.attributes('aria-hidden')).toBe('true')
    expect(svg.findAll('path').map((path) => path.classes()[0])).toEqual(['fill-current', 'fill-primary'])
  })

  it('is what the page and the installed app are called', () => {
    const page = readFileSync(resolve(root, 'index.html'), 'utf8')
    const config = readFileSync(resolve(root, 'vite.config.ts'), 'utf8')

    expect(page).toContain('<title>BookDuet</title>')
    expect(page).toContain('name="apple-mobile-web-app-title" content="BookDuet"')
    expect(config).toContain("name: 'BookDuet'")
    expect(`${page}${config}`).not.toContain("'BookOrbit'")
  })
})

describe('the sign-in picture', () => {
  it('stands beside the form or above it, and lets clicks through', () => {
    const beside = mount(SignInPicture, { props: { split: true } })
    const above = mount(SignInPicture, { props: { split: false } })

    expect(beside.classes()).toEqual(expect.arrayContaining(['sign-in-side', 'pointer-events-none']))
    expect(above.classes()).toEqual(expect.arrayContaining(['sign-in-band', 'pointer-events-none']))
    expect(beside.attributes('alt')).toBe('')
  })
})
