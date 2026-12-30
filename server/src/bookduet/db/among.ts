import { sql, type AnyColumn, type SQL } from 'drizzle-orm';

/** Whether the number is one of these, however many they are: Postgres takes at most 65,535 values in one question, and this is one. */
export const isAmong = (column: AnyColumn, ids: readonly number[]): SQL => sql`${column} = any(${sql.param([...ids])}::int[])`;
