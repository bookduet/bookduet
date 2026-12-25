import { readFileSync } from 'node:fs';
import { join } from 'node:path';

// Reads what the app expects from its own `Messages.kt`, and compares answers with it: no field missing, none unknown.

const ROOT = join(__dirname, '../../..');

interface Field {
  type: string;
  optional: boolean;
}
type Shape = { fields: Map<string, Field> } | { values: Set<string> };

/** The end of what opens at [at]. */
function closing(text: string, at: number): number {
  const [open, close] = [text[at], text[at] === '(' ? ')' : '}'];
  for (let depth = 0, end = at; end < text.length; end++) {
    if (text[end] === open) depth++;
    if (text[end] === close && --depth === 0) return end;
  }
  throw new Error('Messages.kt has a bracket too many');
}

/** Splits at commas, but not inside List<…>, brackets or quotes. */
function parted(text: string): string[] {
  return (text.match(/(?:<[^>]*>|\([^)]*\)|"[^"]*"|[^,<("])+/g) ?? []).map((part) => part.trim()).filter(Boolean);
}

function shapesIn(text: string, outer = ''): [string, Shape][] {
  const found: [string, Shape][] = [];
  const kind = /\b(data|enum) class (\w+)\s*([({])/g;
  for (let match = kind.exec(text); match; match = kind.exec(text)) {
    const start = match.index + match[0].length - 1;
    const end = closing(text, start);
    const [body, name] = [text.slice(start + 1, end), `${outer}${match[2]}`];
    kind.lastIndex = end + 1;
    if (match[1] === 'enum') {
      found.push([name, { values: new Set(parted(body)) }]);
      continue;
    }
    const fields = parted(body).map((field): [string, Field] => {
      const [, called, type, value] = /^val (\w+): ([\w.<>?]+)(\s*=)?/.exec(field)!;
      return [called, { type, optional: !!value }];
    });
    found.push([name, { fields: new Map(fields) }]);
    const inside = /^\s*\{/.exec(text.slice(end + 1));
    if (!inside) continue;
    const brace = end + inside[0].length;
    found.push(...shapesIn(text.slice(brace + 1, closing(text, brace)), `${name}.`));
    kind.lastIndex = closing(text, brace) + 1;
  }
  return found;
}

const kotlin = readFileSync(join(ROOT, 'android/bookduet/server/src/main/kotlin/org/bookduet/server/Messages.kt'), 'utf8');
export const shapes = new Map(shapesIn(kotlin.replace(/\/\*\*[\s\S]*?\*\//g, '').replace(/\/\/.*/g, '')));

export const sample = (name: string): unknown => JSON.parse(readFileSync(join(ROOT, `docs/bookduet/api/${name}.json`), 'utf8'));

/** As Kotlin finds a class: in the one where it is named, then in those around that. */
function nameOf(type: string, outer: string): string {
  if (!outer || shapes.has(`${outer}.${type}`)) return outer ? `${outer}.${type}` : type;
  return nameOf(type, outer.split('.').slice(0, -1).join('.'));
}

/** Everything in which [value] isn't what the app reads as [type]. */
export function wrongIn(value: unknown, type: string, at = '', outer = ''): string[] {
  if (type.endsWith('?')) return value === null ? [] : wrongIn(value, type.slice(0, -1), at, outer);
  const each = /^List<(.*)>$/.exec(type)?.[1];
  if (each) return Array.isArray(value) ? value.flatMap((one, index) => wrongIn(one, each, `${at}[${index}]`, outer)) : [`${at} is no list`];
  const plain = { String: 'string', Boolean: 'boolean', Double: 'number', Int: 'number', Long: 'number' }[type];
  if (plain) {
    const right = typeof value === plain && (!['Int', 'Long'].includes(type) || Number.isInteger(value));
    return right ? [] : [`${at} is no ${type}: ${JSON.stringify(value)}`];
  }
  const name = nameOf(type, outer);
  const shape = shapes.get(name);
  if (!shape) return [`${at}: no such type as ${type}`];
  if ('values' in shape) return shape.values.has(value as string) ? [] : [`${at} is no ${type}: ${JSON.stringify(value)}`];
  if (typeof value !== 'object' || value === null) return [`${at} is no ${type}`];
  const fields = Object.entries(value);
  return [
    ...fields.filter(([name]) => !shape.fields.has(name)).map(([name]) => `${at}.${name} is unknown to the app`),
    ...[...shape.fields].filter(([name, field]) => !field.optional && !(name in value)).map(([name]) => `${at}.${name} is missing`),
    ...fields.flatMap(([called, one]) => {
      const field = shape.fields.get(called);
      return field ? wrongIn(one, field.type, `${at}.${called}`, name) : [];
    }),
  ];
}

/** Every field there is somewhere in it, such as "books[].score". */
export function pathsIn(value: unknown, at = ''): Set<string> {
  if (Array.isArray(value)) return new Set(value.flatMap((each) => [...pathsIn(each, `${at}[]`)]));
  if (typeof value !== 'object' || value === null) return new Set([at]);
  return new Set(Object.entries(value).flatMap(([name, each]) => [`${at}.${name}`, ...pathsIn(each, `${at}.${name}`)]));
}
