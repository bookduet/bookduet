import { Injectable } from '@nestjs/common';

/** One after the other for each reader: two at once would both begin the same history. */
@Injectable()
export class Turns {
  private readonly last = new Map<number, Promise<unknown>>();

  async alone<T>(userId: number, run: () => Promise<T>): Promise<T> {
    const turn = (this.last.get(userId) ?? Promise.resolve()).then(run, run);
    this.last.set(userId, turn);
    try {
      return await turn;
    } finally {
      if (this.last.get(userId) === turn) this.last.delete(userId);
    }
  }
}
