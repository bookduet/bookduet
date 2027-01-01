// GigaEdge lifts its voice at a question mark. In Russian only a question without a word that asks does that: in "Отчего
// бы я мог перестать уважать тебя?" the voice falls. Where this isn't sure, the question stays as the engine reads it.

const END = String.raw`(?![\p{L}\p{N}_-])`;
const LEAD =
  String.raw`(?:(?:и|а|но|да|ну|нет|так|вот|ой|ах|эй|скажи|скажите|слушай|послушай|послушайте|простите|извините|боже мой|господи)` +
  String.raw`${END}(?!\s+ли${END}),?\s+)*`;
const BEFORE = String.raw`(?:(?:о|об|обо|в|во|на|с|со|у|к|ко|от|до|за|из|по|под|над|про|для|без|ради|из-за|перед|при)\s+)?`;
const ASKING =
  'кто|кого|кому|кем|ком|что|чего|чему|чем|чём|как|как(?:ой|ая|ое|ие|ого|ую|им|ими|их|ому)|каков(?:а|о|ы)?|где|куда|откуда|когда|' +
  'почему|зачем|отчего|сколько|скольких|насколько|чей|чья|чьё|чье|чьи|чью|чьего|чьей|чьих';
/** "Что угодно?" asks for nothing, and "Как всегда?" for no manner. */
const SET =
  String.raw`\s+(?:угодно|попало|ли)${END}|` +
  String.raw`(?<=(?<![\p{L}\p{N}_-])как)\s+(?:(?:будто|раз|в прошлый)${END}|(?:всегда|обычно)(?=$|,)|можно\s+(?:\p{L}+ее|больше|меньше|дальше|дольше|раньше|позже|лучше|ближе|чаще|проще|тише)${END})`;
const BREAK = /\s*([,:;…]+)\s*|\s+([—–-])\s+/u;

const BY_A_WORD = new RegExp(String.raw`^${LEAD}${BEFORE}(?:${ASKING})${END}(?!${SET}|\s+[—–-]\s)\s+`, 'iu');
const BY_LI = /(?:^|\s)([\p{L}\p{N}_-]+)\s+ли(?![\p{L}\p{N}_-])(\s+\p{L})?/iu;
const LEADING = new RegExp(String.raw`^${LEAD}`, 'iu');
const NO_QUESTION = /^(?:что|то|вряд|едва|мало|чуть|ой)$/i;
/** "Не правда ли?", but not "Правда ли это?". */
const ONLY_WITH_MORE = /^(?:правда|так)$/i;

const ADDRESSED =
  /^(?:мама|мам|мамочка|папа|пап|папочка|доктор|господин|госпожа|господа|сударь|сударыня|голубчик|братец|брат|друг|мой|моя|милый|милая|дорогой|дорогая|дети|ребята|товарищ|\p{Lu}[\p{L}-]*)$/u;
/** What goes on with the question, and asks nothing else. */
const GOES_ON = new RegExp(String.raw`^${BEFORE}(?:${ASKING}|если|чтобы|пока|раз|хотя|котор\p{L}+)${END}`, 'iu');

/** Whether the voice falls at the end of this [sentence], though it is a question. */
export function falls(sentence: string): boolean {
  if (!/\?[?!.…]*[»"”]?$/.test(sentence)) return false;
  const text = sentence
    .replaceAll('\u0301', '')
    .replace(/^[^\p{L}\p{N}]+/u, '')
    .replace(/[^\p{L}\p{N}]+$/u, '');
  return asksByLi(text.slice(LEADING.exec(text)?.[0].length)) || asksByAWord(text);
}

function asksByLi(text: string): boolean {
  const [, before, more] = BY_LI.exec(text.split(',', 1)[0]) ?? [];
  return !!before && !NO_QUESTION.test(before) && (!!more || !ONLY_WITH_MORE.test(before));
}

function asksByAWord(text: string): boolean {
  const asked = BY_A_WORD.exec(text)?.[0];
  // "Кто это сделал, ты?" asks twice, and the voice rises. With a name behind the comma it falls all the same.
  if (!asked) return false;
  const [, ...rest] = text.slice(asked.length).split(BREAK);
  for (let at = 0; at < rest.length; at += 3) {
    const [mark, , part] = rest.slice(at, at + 3);
    if (GOES_ON.test(part)) continue;
    // Behind a dash or a colon a name is an answer: "Кто это — Анна?"
    if (!/[,…]/.test(mark ?? '') || !part.split(/\s+/).every((word) => ADDRESSED.test(word))) return false;
  }
  return true;
}
