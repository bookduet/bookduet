import type { ServerVoice } from '@bookorbit/types'
import { sharedAnswer } from '../sharedAnswer'

/** The voices that the server offers its readers. None when it has no engine, or its owner wants none. */
export const useOfferedVoices = sharedAnswer<{ voices: ServerVoice[] }>('/api/v1/bookduet/voices')
