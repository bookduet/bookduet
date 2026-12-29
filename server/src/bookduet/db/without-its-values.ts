/** What the reader reads mustn't end up in the log, and an error of the database has all that was to be kept in it. */
export async function withoutItsValues<T>(kept: PromiseLike<T>): Promise<T> {
  try {
    return await kept;
  } catch (error) {
    const { code } = ((error as Error).cause ?? error) as { code?: string };
    // eslint-disable-next-line preserve-caught-error -- it is what must not get out
    throw new Error(`Could not be kept: ${code ?? 'no answer from the database'}`);
  }
}
