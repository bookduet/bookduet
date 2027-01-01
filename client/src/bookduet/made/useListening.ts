import { computed, onScopeDispose, ref, shallowRef } from 'vue'
import type { MadeBook, MadeText } from '@bookorbit/types'
import { useAuth } from '@/features/auth/composables/useAuth'
import { api } from '@/lib/api'
import { jsonBody } from '@/lib/api-json'
import { registerAudioFocusOwner, releaseAudioFocusOwner, requestAudioFocus } from '@/lib/audio-focus'
import { aroundOf } from './around'
import { further, keepPlace, type Place, placeIn } from './places'

const VOICES = '/api/v1/bookduet/voices'
const MADE = '/api/v1/bookduet/made'
/** So many sentences are fetched before they are needed. */
const AHEAD = 2

const FRONT: Place = { chapter: 0, sentence: 0 }

async function answered(response: Promise<Response>): Promise<Response> {
  const answer = await response
  if (!answer.ok) throw new Error(`The server answered with ${answer.status}`)
  return answer
}

/** What is fetched once, and again when it failed. */
function keeping<T>() {
  const all = new Map<string, Promise<T>>()
  return {
    get(key: string, fetched: () => Promise<T>): Promise<T> {
      const before = all.get(key)
      if (before) return before
      const now = fetched()
      all.set(key, now)
      now.catch(() => all.delete(key))
      return now
    },
    keepOnly(keys: readonly string[]): void {
      for (const key of all.keys()) if (!keys.includes(key)) all.delete(key)
    },
  }
}

/** Reads a book that is ready aloud, one sentence after the other. It ends when the page is left. */
export function useListening() {
  const { user } = useAuth()
  const book = shallowRef<MadeBook | null>(null)
  const place = ref<Place>(FRONT)
  const text = shallowRef<MadeText | null>(null)
  /** It speaks, or will as soon as the sound is there. */
  const isOn = ref(false)
  const failed = ref(false)
  const sentence = computed(() => text.value?.sentences[place.value.sentence] ?? '')
  const counts = computed(() => book.value?.chapters.map(({ sentences }) => sentences) ?? [])

  // One for all sentences: a browser lets it go on by itself once the reader started it.
  const audio = new Audio()
  let url = ''
  /** The sentence that [audio] has. */
  let loaded = ''
  /** Goes up whenever something else is wanted, so that a late answer knows that it is too late. */
  let turn = 0

  const texts = keeping<MadeText>()
  const sounds = keeping<Blob>()
  const nameOf = ({ chapter, sentence }: Place) => `${chapter}:${sentence}`

  function textOf({ key }: MadeBook, { chapter }: Place): Promise<MadeText> {
    return texts.get(`${chapter}`, async () => {
      const response = await answered(api(`${MADE}/${encodeURIComponent(key)}/chapters/${chapter}`))
      return (await response.json()) as MadeText
    })
  }

  function soundOf(of: MadeBook, at: Place): Promise<Blob> {
    return sounds.get(nameOf(at), async () => {
      const read = await textOf(of, at)
      const said = { text: read.sentences[at.sentence], ...(read.book ? { book: read.book } : {}), ...aroundOf(read, at.sentence) }
      return (await answered(api(`${VOICES}/${encodeURIComponent(of.voice)}/say`, jsonBody('POST', said)))).blob()
    })
  }

  /** Fetches the next ones, so that there is no gap. What goes wrong with them shows when their turn comes. */
  function fetchAhead(of: MadeBook): void {
    const next = Array.from({ length: AHEAD }, (_, at) => further(counts.value, place.value, at + 1)).filter((at) => at !== null)
    sounds.keepOnly([place.value, ...next].map(nameOf))
    for (const at of next) soundOf(of, at).catch(() => undefined)
  }

  function load(sound: Blob, name: string): void {
    if (url) URL.revokeObjectURL(url)
    url = URL.createObjectURL(sound)
    audio.src = url
    loaded = name
  }

  /** Shows the sentence at [place], and says it when it is on. */
  async function go(): Promise<void> {
    const of = book.value
    if (!of) return
    const mine = ++turn
    const at = place.value
    failed.value = false
    try {
      const read = await textOf(of, at)
      if (turn !== mine) return
      text.value = read
      if (!isOn.value) return
      if (loaded !== nameOf(at)) {
        const sound = await soundOf(of, at)
        if (turn !== mine) return
        load(sound, nameOf(at))
        if (!isOn.value) return
      }
      requestAudioFocus('chapter-preview')
      const playing = audio.play()
      fetchAhead(of)
      await playing
    } catch (error) {
      // Paused before it began.
      if (turn !== mine || (error instanceof DOMException && error.name === 'AbortError')) return
      isOn.value = false
      // Some browsers want another press when the sound took long. It is there now.
      failed.value = !(error instanceof DOMException && error.name === 'NotAllowedError')
    }
  }

  async function move(to: Place): Promise<void> {
    if (!book.value) return
    audio.pause()
    // Also the same sentence begins anew.
    loaded = ''
    if (to.chapter !== place.value.chapter) text.value = null
    place.value = to
    if (user.value) keepPlace(user.value.id, book.value.key, to)
    await go()
  }

  function pause(): void {
    // What is on its way is only shown now.
    isOn.value = false
    audio.pause()
  }

  async function play(): Promise<void> {
    if (!book.value || isOn.value) return
    isOn.value = true
    await go()
  }

  async function step(by: 1 | -1): Promise<void> {
    const to = further(counts.value, place.value, by)
    if (to) return move(to)
    // The end. Whoever listens again begins at the front.
    pause()
    await move(further(counts.value, FRONT, 0) ?? FRONT)
  }

  const toChapter = (chapter: number) => move(further(counts.value, { chapter, sentence: 0 }, 0) ?? FRONT)

  /** Goes on where this reader stopped. */
  async function open(chosen: MadeBook): Promise<void> {
    if (book.value?.key !== chosen.key) {
      close()
      book.value = chosen
      const before = user.value && placeIn(user.value.id, chosen.key)
      const isThere = before && before.sentence >= 0 && before.sentence < (counts.value[before.chapter] ?? 0)
      place.value = isThere ? before : (further(counts.value, FRONT, 0) ?? FRONT)
    }
    await play()
  }

  function close(): void {
    if (!book.value) return
    turn++
    pause()
    if (url) URL.revokeObjectURL(url)
    url = ''
    loaded = ''
    audio.removeAttribute('src')
    book.value = null
    text.value = null
    failed.value = false
    texts.keepOnly([])
    sounds.keepOnly([])
  }

  const isCurrent = () => loaded === nameOf(place.value)
  audio.onended = () => {
    if (isCurrent()) void step(1)
  }
  // The browser has buttons for it too, and pauses when the headphones go. It tells of our own pauses as well,
  // when another sentence is already on its way.
  audio.onpause = () => {
    if (audio.paused && !audio.ended && isCurrent()) isOn.value = false
  }
  audio.onplay = () => {
    if (audio.paused) return
    // The reader went elsewhere while it was paused.
    if (!isCurrent()) audio.pause()
    void play()
  }
  registerAudioFocusOwner('chapter-preview', pause)
  onScopeDispose(() => {
    close()
    releaseAudioFocusOwner('chapter-preview')
  })

  return { book, place, sentence, isOn, failed, open, close, play, pause, step, toChapter }
}
