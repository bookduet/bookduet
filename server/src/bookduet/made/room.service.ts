import { Injectable } from '@nestjs/common';

import { SystemCron } from '../../common/decorators/system-cron.decorator';
import { StressesService } from '../stresses/stresses.service';
import { CorrectionsService } from '../voices/corrections.service';
import { Said } from '../voices/said';
import { VoicesService } from '../voices/voices.service';
import { VoicesSettings } from '../voices/voices.settings';
import { MadeRepository } from './made.repository';

const GIGABYTE = 1e9;

/** Fewer gaps than that are filled while somebody listens. */
const mostGaps = (sentences: number) => Math.max(1, sentences * 0.1);

/** Keeps the sound within the space that the owner of the server gives it. */
@Injectable()
export class RoomService {
  constructor(
    private readonly repository: MadeRepository,
    private readonly voices: VoicesService,
    private readonly chosen: VoicesSettings,
    private readonly said: Said,
    private readonly corrections: CorrectionsService,
    private readonly stresses: StressesService,
  ) {}

  @SystemCron('30 4 * * *')
  async everyDay(): Promise<void> {
    await this.said.makeRoom((await this.chosen.get()).gigabytes * GIGABYTE);
    await this.recount();
  }

  /** Whoever wants a book again that was ready asks for it again. One that waits is made from the first gap on. */
  private async recount(): Promise<void> {
    for (const { id, userId, book, voice, chapters, state, looked } of await this.repository.all()) {
      // Until its words are looked at, its sound may have other names than its sentences would have now.
      if (state === 'Ready' && !looked && this.stresses.canAsk && this.voices.isStressed(voice)) continue;
      const correct = await this.corrections.of(userId, book);
      for (const [at, { made, mute = [] }] of chapters.entries()) {
        const kept = await this.voices.kept(voice, (await this.repository.toldIn(id, at)).slice(0, made), correct);
        const gaps = [...kept.keys()].filter((number) => !kept[number] && !mute.includes(number));
        if (gaps.length > mostGaps(made)) await this.repository.lost(id, at, gaps[0]);
      }
    }
  }
}
