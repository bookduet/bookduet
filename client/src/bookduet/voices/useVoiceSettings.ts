import { onScopeDispose, ref } from 'vue'
import type { VoiceSettings, VoiceSettingsUpdate } from '@bookorbit/types'
import { api } from '@/lib/api'
import { requestAudioFocus } from '@/lib/audio-focus'

const PATH = '/api/v1/bookduet/voices'

/** Null when there is no answer, or none that makes sense. */
async function ask(init?: RequestInit): Promise<VoiceSettings | null> {
  try {
    const response = await api(`${PATH}/settings`, init)
    return response.ok ? ((await response.json()) as VoiceSettings) : null
  } catch {
    return null
  }
}

const chosenIn = ({ isOn, onlyAtNight, gigabytes, voices }: VoiceSettings): VoiceSettingsUpdate => ({
  isOn,
  onlyAtNight,
  gigabytes,
  voices: voices.filter(({ isOffered }) => isOffered).map(({ id }) => id),
})

/** What the owner of the server chooses about its voices. Each change is sent at once, one after the other. */
export function useVoiceSettings() {
  const settings = ref<VoiceSettings | null>(null)
  const failed = ref(false)
  const isBusy = ref(false)

  async function load(): Promise<void> {
    settings.value = await ask()
    failed.value = !settings.value
  }

  /** False when the server didn't take it. When its answer is lost, what it has says whether it did. */
  async function change(what: Partial<VoiceSettingsUpdate>): Promise<boolean> {
    if (!settings.value || isBusy.value) return true
    isBusy.value = true
    const body = JSON.stringify({ ...chosenIn(settings.value), ...what })
    const answer = await ask({ method: 'PUT', headers: { 'Content-Type': 'application/json' }, body })
    settings.value = answer ?? (await ask()) ?? settings.value
    isBusy.value = false
    return JSON.stringify(chosenIn(settings.value)) === body
  }

  void load()
  return { settings, failed, isBusy, load, change }
}

/** Lets one hear a voice. Only one speaks at a time, and none once the page is left. */
export function useVoiceSample() {
  /** The id of the voice that speaks, or is about to. */
  const speaking = ref<string | null>(null)
  let sound: { audio: HTMLAudioElement; url: string } | null = null
  /** Goes up with every start and stop, so that a late answer knows that it is too late. */
  let turn = 0

  function stop(): void {
    turn++
    speaking.value = null
    if (!sound) return
    sound.audio.pause()
    URL.revokeObjectURL(sound.url)
    sound = null
  }

  /** False when it can't be heard. */
  async function listen(id: string): Promise<boolean> {
    stop()
    const mine = turn
    speaking.value = id
    try {
      const response = await api(`${PATH}/${id}/sample`)
      if (!response.ok) throw new Error(`The sample was answered with ${response.status}`)
      const blob = await response.blob()
      if (turn !== mine) return true
      // Under this name it stops whatever else the website reads or plays.
      requestAudioFocus('chapter-preview')
      const url = URL.createObjectURL(blob)
      const audio = new Audio(url)
      sound = { audio, url }
      audio.onended = stop
      await audio.play()
      return true
    } catch {
      if (turn !== mine) return true
      stop()
      return false
    }
  }

  onScopeDispose(stop)
  return { speaking, listen, stop }
}
