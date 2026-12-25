import type { NodePgDatabase } from 'drizzle-orm/node-postgres';

/** BookOrbit's connection. Our tables are named with their schema, so it serves both. */
export type Db = NodePgDatabase<any>;
/** The same, inside a transaction or out of it. */
export type Tx = Pick<Db, 'select' | 'insert' | 'update' | 'delete' | 'execute'>;
