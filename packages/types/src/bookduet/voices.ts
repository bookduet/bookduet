export interface ServerVoice {
  id: string;
  name: string;
  language: string;
  about: string;
}

/** What the owner of the server chooses about its AI voices. */
export interface VoiceChoice {
  isOn: boolean;
  /** Whole books are made at night only. What somebody listens to now is always made at once. */
  onlyAtNight: boolean;
  /** So much sound is kept. What nobody heard for longest goes first. */
  gigabytes: number;
}

export interface VoiceSettings extends VoiceChoice {
  /** False when no engine runs beside the server. */
  isSetUp: boolean;
  usedBytes: number;
  /** All there are. The usual ones are offered until the owner chooses. */
  voices: (ServerVoice & { isUsual: boolean; isOffered: boolean })[];
}

export interface VoiceSettingsUpdate extends VoiceChoice {
  /** The ids of those that are offered. */
  voices: string[];
}
