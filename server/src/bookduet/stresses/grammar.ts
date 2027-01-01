import type { Doubt } from './words';

// Most Russian nouns with two stresses are one thing in the genitive, or many: "нет руки́", "ру́ки". Often the words around
// them tell which. Tried on 160 000 places in 600 books: where these rules say something, they are right 98 times in 100.
// The language model is asked only about the rest.

const set = (words: string) => new Set(words.split(' '));

/** After these there is always one thing, in the genitive. */
const ONE = set(
  'ни два две три четыре оба обе полтора полторы из изо из-за из-под от ото до без безо для у около после возле вокруг ' +
    'кроме против среди мимо вдоль ради вместо насчёт насчет внутри вне нет с со',
);
/** And after these many: with one thing the word would be written otherwise. */
const MANY = set('в во на за через сквозь про под');
/** But "через года два" are two years. */
const A_FEW = /^\s(?:[–—-]\s?)?(?:два|две|три|четыре|полтора)(?![а-яё])/i;

const AMOUNTS = set('много немного мало немало сколько столько побольше поменьше чуть-чуть');
const A_NUMBER = /(?:^|[^\d.,])(?:\d*[02-9])?[2-4]\s$/;

/** "Старого дома", but not "у него дома". */
const ONE_HIS = /^(?!(?:его|него|всего|чего|ничего|кого|никого|некого|нечего|отчего|ого|итого|того)$).*[ое]го$/;
/** Only endings that no noun has: "травой" and "рекой" say nothing about the next word. */
const ONE_HERS =
  /^(?:этой|той|моей|твоей|своей|нашей|вашей|всей|одной|другой|самой|левой|правой|какой|каждой|любой|первой|второй|третьей|.+(?:еской|йской|дской|нской|нной|льной|шней|[юуая]щей))$/;
/** Nor these: "здание" and "движение" are nouns. */
const MANY_THESE =
  /^(?:эти|те|мои|твои|свои|наши|ваши|чьи|одни|синие|последние|верхние|нижние|передние|задние|соседние|средние|внешние|древние|горячие|.+(?:ые|кие|гие|хие|шие|щие|жие))$/;

/** Where a part of a sentence begins, and maybe "его" stands. */
const PART_BEGINS = /(?:^|[,;:—–«„"(!?…])[\s«„"—–-]*(?:(?:его|её|ее|их)\s+)?$/i;
/** What many do: "дрожали", "не поднялись", "блестят". */
const THEY_DO = /^\s(?:не\s)?(?!если(?![а-яё]))[а-яё]+(?:[аеиоуыюяё]ли|[аеиоуыюяё]лись|[аую]ют|утся|ются|ятся|атся)(?![а-яё-])/i;
const SENTENCE_BEGINS = /(?:^|[.!?…]\s|(?:^|\s)[–—-]\s)[\s«„"(–—-]*$/;
/** "Письма не было": then it is one. */
const IS_NOT = /(?<![а-яё])(?:не\s+(?:было|будет|оказалось|видно|хват|осталось|стало|имел|найти|нашл)|нет(?![а-яё]))/i;
/** Of these one has some: "Воды!" And "дома" is also at home, "Тома" a name. */
const SOME = set(
  'дома тома воды вина хлеба масла снега крупы крови колбасы кислоты смолы росы травы земли года вечера утра часа века меха цвета рода',
);

/** They are spoken of in pairs, unless a word before says otherwise. */
const FACE = set('глаза губы слезы щеки');
const LIMBS = set('руки ноги');
/** "Краем глаза", "движением руки". */
const OF_IT =
  /^(?:кра(?:й|я|ю|е|ем|ём)|краеш[а-яё]+|угол|угл[а-яё]+|уголок|уголо?ч?к[а-яё]+|цвет|(?:микро)?хирург[а-яё]+|бел(?:ок|к[а-яё]+)|зрач[а-яё]+|радуж[а-яё]+|сетчат[а-яё]+|орбит[а-яё]+|хрустал[а-яё]+|дн[оа]|век[оа]|косн[а-яё]+|каса[а-яё]+|протез[а-яё]*|яблок[а-яё]*|уровн[а-яё]+|част[ьи]|кож[а-яё]+|кончик[а-яё]*|половин[а-яё]+|движени[а-яё]+|мускул[а-яё]*|мышц[а-яё]*|выражени[а-яё]+|лиш[а-яё]+|потер[яюие][а-яё]*)$/;
const TO_WHOM = set('мне тебе ей ему нам вам им себе ней нему другу');
/** "Скрестил", "вытянув", "держа", but nothing that asks for the genitive, such as "просил". */
const DOES = new RegExp(
  '^(?!(?:сила|скала|часть|кисть|кость|плоть|смерть|власть|память|опять|пять|мать|есть|хоть|путь|чуть|рукав|состав|был[аи]?|стал[аи]?)$|' +
    '(?:вы|по|ис|за)?прос|(?:по)?треб|(?:по|подо)?жда|ожид|(?:по)?жел|(?:за)?хоте|иска|лиш|избе[жг]|стои|достиг|доби)' +
    '[а-яё]*(?:[аеиоуыяю]л[аи]?|[аеиоуыяю]ть|[иуаеыя]в|ая|яя|уя|жа)$',
);

const BEFORE = /(?:([а-яё-]+)\s)?([а-яё-]+)\s$/;

/** How the word in question is said in [sentence], as far as grammar tells. */
export function ruled(sentence: string, { at, word, readings }: Doubt): string | null {
  const number = numberOf(word.toLowerCase(), sentence.slice(0, at), sentence.slice(at + word.length));
  return (number && readings.find((reading) => reading.number === number)?.said) ?? null;
}

function numberOf(word: string, before: string, after: string): 'one' | 'many' | null {
  const [, last = '', next = ''] = BEFORE.exec(before.toLowerCase()) ?? [];
  const isLimb = LIMBS.has(word);
  const isFace = FACE.has(word);
  if (ONE.has(next)) return 'one';
  if (MANY.has(next) && !A_FEW.test(after)) return 'many';
  if (AMOUNTS.has(next)) return isLimb || isFace ? null : 'one';
  if (A_NUMBER.test(before)) return 'one';
  // "У Лютого руки в крови" are his hands.
  if (ONE_HIS.test(next)) return last === 'у' && (isLimb || isFace) && !/^(?:лев|прав)ого$/.test(next) ? null : 'one';
  if (ONE_HERS.test(next)) return 'one';
  if (MANY_THESE.test(next) && word !== 'дома') return 'many';
  if ((isLimb || isFace) && OF_IT.test(next)) return 'one';
  if (!SOME.has(word) && PART_BEGINS.test(before) && THEY_DO.test(after)) return 'many';
  if (isFace && (TO_WHOM.has(next) || !/(?:[ое]й|^(?:ни|одна))$/.test(next))) return 'many';
  if (isLimb && (TO_WHOM.has(next) || (DOES.test(next) && last !== 'не'))) return 'many';
  const isLeft = SOME.has(word) || IS_NOT.test(after) || A_FEW.test(after) || /^\s?!/.test(after);
  return !isLeft && SENTENCE_BEGINS.test(before) ? 'many' : null;
}
