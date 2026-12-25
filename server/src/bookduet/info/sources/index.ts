import type { Type } from '@nestjs/common';

import type { InfoSource } from '../info-source';
import { Amazon } from './amazon';
import { AmazonShop } from './amazonshop';
import { AppleBooks } from './apple';
import { Audible } from './audible';
import { FantLab } from './fantlab';
import { Goodreads } from './goodreads';
import { GooglePlay } from './googleplay';
import { Hardcover } from './hardcover';
import { Kobo } from './kobo';
import { LibriVox } from './librivox';
import { LibroFm } from './librofm';
import { LitresShop } from './litresshop';
import { LiveLib } from './livelib';
import { NewYorkTimes } from './nytimes';
import { OpenLibrary } from './openlibrary';
import { YandexBooks } from './yandexbooks';

/** Every source of ours, in the order they are asked and shown. A new one is a folder and a line here. */
export const SOURCES: Type<InfoSource>[] = [
  OpenLibrary,
  FantLab,
  Hardcover,
  LibriVox,
  LiveLib,
  Goodreads,
  Amazon,
  Audible,
  YandexBooks,
  NewYorkTimes,
  AppleBooks,
  Kobo,
  LibroFm,
  AmazonShop,
  LitresShop,
  GooglePlay,
];
