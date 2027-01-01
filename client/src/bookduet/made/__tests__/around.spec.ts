import { describe, expect, it } from 'vitest'
import { aroundOf } from '../around'

describe('Where a sentence stands', () => {
  const sentences = ['One.', 'Two.', 'Three.']

  it('is its paragraph, and what comes after that', () => {
    const text = { sentences, paragraphs: [1, 2] }
    expect(aroundOf(text, 0)).toEqual({ paragraph: ['One.'], at: 0, next: 'Two.' })
    expect(aroundOf(text, 2)).toEqual({ paragraph: ['Two.', 'Three.'], at: 1 })
  })

  it('is a part of a very long paragraph', () => {
    const long = Array.from({ length: 251 }, (_, at) => `${at}.`)
    const text = { sentences: ['First.', ...long], paragraphs: [1, 251] }
    expect(aroundOf(text, 101)).toEqual({ paragraph: long.slice(100, 200), at: 0, next: '200.' })
    expect(aroundOf(text, 251)).toEqual({ paragraph: long.slice(200), at: 50 })
  })

  it('is not known of a book that was made before', () => {
    expect(aroundOf({ sentences }, 1)).toEqual({})
  })
})
