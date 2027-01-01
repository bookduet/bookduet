// GigaEdge lifts its voice at a question mark. In Russian only a question without a word that asks does that: in "Отчего
// бы я мог перестать уважать тебя?" the voice falls. Where this isn't sure, the question stays as the engine reads it.

const END = String.raw`(?![\p{L}\p{N}_\p{M}-])`;
const LEAD = String.raw`(?:(?:и|а|но|да|ну|нет|так|вот|ой|ах|эй|скажи|скажите|слушай|послушай|послушайте|простите|извините|боже мой|господи)${END},?\s+)*`;
const BEFORE = String.raw`(?:(?:о|об|обо|в|во|на|с|со|у|к|ко|от|до|за|из|по|под|над|про|для|без|ради|из-за|перед|при)\s+)?`;
const ASKING =
  'кто|кого|кому|кем|ком|что|чего|чему|чем|чём|как|как(?:ой|ая|ое|ие|ого|ую|им|ими|их|ому)|каков(?:а|о|ы)?|где|куда|откуда|когда|' +
  'почему|зачем|отчего|сколько|скольких|насколько|чей|чья|чьё|чье|чьи|чью|чьего|чьей|чьих';

const BY_A_WORD = new RegExp(String.raw`^${LEAD}${BEFORE}(${ASKING})${END}(?!,|\s+(?:будто|раз)${END})`, 'iu');
/** These never start a clause that only tells when or where. */
const ALWAYS = /^(?:почему|зачем|отчего|откуда)$/i;
const BY_LI = new RegExp(String.raw`^${LEAD}[^,]*?(?<before>[\p{L}\p{N}_-]+)\s+ли${END}`, 'iu');
const NO_QUESTION = /^(?:что|то|вряд|едва|мало|чуть)$/i;

const ADDRESSED =
  /^(?:мам[аоы]ч?к?[аи]?|пап[аоы]ч?к?[аи]?|доктор|господин|госпожа|господа|сударь|сударыня|голубчик|братец|брат|друг|мой|моя|милый|милая|дорогой|дорогая|дети|ребята|товарищ|\p{Lu}[\p{L}-]*)$/u;

const words = (text: string): string[] => text.match(/[\p{L}\p{N}_-]+/gu) ?? [];

export function falls(sentence: string): boolean {
  if (!/\?[?!.…]*[»"”]?$/.test(sentence)) return false;
  const text = sentence.replaceAll('\u0301', '').replace(/^[^\p{L}\p{N}]+/u, '');
  const li = BY_LI.exec(text)?.groups?.before;
  if (li && !NO_QUESTION.test(li)) return true;
  const asking = BY_A_WORD.exec(text)?.[1];
  if (!asking || words(text).length < 2) return false;
  const rest = text.slice(text.toLowerCase().indexOf(asking.toLowerCase()));
  if (ALWAYS.test(asking) || !rest.includes(',')) return true;
  // "Когда он пришёл, ты спал?" asks for no time. With a name behind the comma it is a question all the same.
  return words(rest.slice(rest.indexOf(',') + 1)).every((word) => ADDRESSED.test(word));
}
