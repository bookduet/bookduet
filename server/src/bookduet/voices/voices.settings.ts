import { Injectable } from '@nestjs/common';

import type { VoiceSettingsUpdate } from '@bookorbit/types';
import { AppSettingsRepository } from '../../modules/app-settings/app-settings.repository';
import { SPEAKERS } from './catalogue';

const KEY = 'bookduet_voices';

/** What the owner chose, in the server's table of settings. */
@Injectable()
export class VoicesSettings {
  constructor(private readonly settings: AppSettingsRepository) {}

  async get(): Promise<VoiceSettingsUpdate> {
    const chosen = await this.settings.findByKey(KEY);
    const usual = { isOn: true, onlyAtNight: false, gigabytes: 50, voices: SPEAKERS.filter(({ isUsual }) => isUsual).map(({ id }) => id) };
    return { ...usual, ...(chosen ? (JSON.parse(chosen.value) as Partial<VoiceSettingsUpdate>) : {}) };
  }

  async set({ isOn, onlyAtNight, gigabytes, voices }: VoiceSettingsUpdate): Promise<void> {
    await this.settings.upsert(KEY, JSON.stringify({ isOn, onlyAtNight, gigabytes, voices }));
  }
}
