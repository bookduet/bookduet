import { computed, onScopeDispose, ref, shallowRef } from 'vue'
import type { MadeBook, WordsToCheck } from '@bookorbit/types'
import { api } from '@/lib/api'
import { jsonBody } from '@/lib/api-json'
import { registerAudioFocusOwner, releaseAudioFocusOwner, requestAudioFocus } from '@/lib/audio-focus'
import { send, useAnswer } from '../useAnswer'

export type WordToCheck = WordsToCheck['words'][number]

/** The words of a book that only its reader can settle. Whoever settles one hears its sentence. */
export function useWordsToCheck(book: () => MadeBook | undefined) {
  const path = computed(() => (book() ? `/api/v1/bookduet/made/${encodeURIComponent(book()!.key)}/words` : null))
  const { answer, isLoading, failed, load } = useAnswer<WordsToCheck>(() => path.value)
  /** What was settled since the answer came. */
  const settled = shallowRef(new Map<WordToCheck, string>())
  const isMute = ref(false)
  const saidOf = (word: WordToCheck) => settled.value.get(word) ?? word.said

  const audio = new Audio()
  let url = ''
  /** Goes up with every sentence, so that a late one knows that it is too late. */
  let turn = 0

  async function say(text: string): Promise<void> {
    const mine = ++turn
    audio.pause()
    isMute.value = false
    const called = answer.value?.book
    const response = await api(
      `/api/v1/bookduet/voices/${encodeURIComponent(book()!.voice)}/say`,
      jsonBody('POST', { text, ...(called ? { book: called } : {}) }),
    ).catch(() => null)
    const sound = response?.ok ? await response.blob().catch(() => null) : null
    if (mine !== turn) return
    if (!sound) return void (isMute.value = true)
    if (url) URL.revokeObjectURL(url)
    url = URL.createObjectURL(sound)
    audio.src = url
    requestAudioFocus('chapter-preview')
    await audio.play().catch((error: unknown) => {
      if (mine === turn && !(error instanceof DOMException && error.name === 'AbortError')) isMute.value = true
    })
  }

  /** False when it didn't work. */
  async function settle(word: WordToCheck, said: string): Promise<boolean> {
    const { chapter, sentence, at, text } = word
    if (saidOf(word) !== said) {
      if (!path.value || !(await send(path.value, 'PUT', { chapter, sentence, at, said }))) return false
      settled.value = new Map(settled.value).set(word, said)
    }
    void say(text)
    return true
  }

  registerAudioFocusOwner('chapter-preview', () => audio.pause())
  onScopeDispose(() => {
    turn++
    audio.pause()
    if (url) URL.revokeObjectURL(url)
    releaseAudioFocusOwner('chapter-preview')
  })

  return { answer, isLoading, failed, load, saidOf, settle, isMute }
}
