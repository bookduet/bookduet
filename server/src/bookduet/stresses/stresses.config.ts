import { registerAs } from '@nestjs/config';

export const stressesConfig = registerAs('bookduetStresses', () => ({
  /** Where a language model answers as OpenAI's do. Without one the voice settles every stress itself. */
  judgeUrl: process.env.STRESS_JUDGE_URL?.trim().replace(/(\/v1)?\/*$/, '') || undefined,
  judgeModel: process.env.STRESS_JUDGE_MODEL?.trim() || 'default',
  /** Splash knows "background": whoever else asks goes first. Others may refuse what they don't know. */
  judgePriority: process.env.STRESS_JUDGE_PRIORITY?.trim() || undefined,
}));
