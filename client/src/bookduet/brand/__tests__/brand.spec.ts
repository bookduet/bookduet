import { readFileSync, readdirSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { sourceUrl, withOurName } from '../brand'

type Tree = { [key: string]: string | Tree }

const locales = resolve(process.cwd(), 'src/locales')

function texts(tree: Tree, path = ''): [string, string][] {
  return Object.entries(tree).flatMap(([key, value]) =>
    typeof value === 'string' ? [[`${path}${key}`, value] as [string, string]] : texts(value, `${path}${key}.`),
  )
}

describe('withOurName', () => {
  it('puts our name in the texts, at any depth, and leaves the rest', () => {
    expect(withOurName({ a: 'Restart BookOrbit.', b: { c: 'Vraag het BookOrbitů', d: 'Nothing' } })).toEqual({
      a: 'Restart BookDuet.',
      b: { c: 'Vraag het BookDuetů', d: 'Nothing' },
    })
  })

  it('keeps the name where it means BookOrbit itself, but not in the title above it', () => {
    const notices = { title: 'About BookOrbit', about: 'About BookOrbit', contributors: 'The BookOrbit contributors' }

    expect(withOurName({ components: { legalNotices: notices } })).toEqual({
      components: { legalNotices: { title: 'About BookDuet', about: 'About BookDuet', contributors: 'The BookOrbit contributors' } },
    })
  })

  it('keeps the name of the plugin where a text names both', () => {
    const texts = { settings: { reader: { koreader: { renameDevice: { description: 'BookOrbit shows it, and the BookOrbit plugin too.' } } } } }

    expect(withOurName(texts).settings.reader.koreader.renameDevice.description).toBe('BookDuet shows it, and the BookOrbit plugin too.')
  })

  it('keeps the name in the names of files and addresses', () => {
    expect(withOurName({ a: 'Copy bookorbit.koplugin from guides.bookorbit.app' })).toEqual({
      a: 'Copy bookorbit.koplugin from guides.bookorbit.app',
    })
  })

  it.each(readdirSync(locales).filter((file) => file.endsWith('.json')))('leaves the name in %s only where it means BookOrbit', (file) => {
    const messages = withOurName(JSON.parse(readFileSync(resolve(locales, file), 'utf8')) as Tree)
    const left = texts(messages)
      .filter(([, text]) => /Book[Oo]rbit/.test(text))
      .map(([key]) => key)

    expect(left.filter((key) => !/legalNotices|sidebar.support|koreader|storyGuide|mobileAppsSubtitle/.test(key))).toEqual([])
  })
})

describe('sourceUrl', () => {
  it('leads to the exact version that runs', () => {
    expect(sourceUrl('v0.1.7')).toBe('https://github.com/bookduet/bookduet/tree/v0.1.7')
    expect(sourceUrl('sha-dad6f327f123')).toBe('https://github.com/bookduet/bookduet/tree/dad6f327f123')
  })

  it('leads to the project when the version has no name there', () => {
    expect(sourceUrl('Local build')).toBe('https://github.com/bookduet/bookduet')
    expect(sourceUrl('')).toBe('https://github.com/bookduet/bookduet')
  })
})
