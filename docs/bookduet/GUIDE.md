# How things work

Short answers for readers. To build or change the app, start at [FORK.md](../../FORK.md).

## Put your books in

The app needs no account. Add as many sources as you like, now or later, in More, Sources:

- **Books on this phone.** Pick a folder. The files are read where they are: nothing is copied, moved or changed.
- **Your server.** BookDuet or BookOrbit, Calibre, Audiobookshelf, Komga, Kavita, or any catalogue with an OPDS address.
- **Free books.** Project Gutenberg, Standard Ebooks, Wikisource and LibriVox are there from the start. Turn off what you don't want in Shops and free books.

It reads EPUB, FB2, AZW3, MOBI, PDF, comics (CBZ) and text files, and plays M4B, MP3, M4A, MP4, Opus, OGG, FLAC and AAC. A file protected by its shop opens only in that shop's app. The app says so and offers to open it.

One book that is in several places is shown once, with its text and its recording together.

**Which one do I sign in to?** A server's address can have a port and a path, such as `home.example:8444/books`. If something else answers there, the app says what it found.

## Read and listen

- Tap the middle of the page for the controls. Play is at the bottom: hold it to choose who reads.
- A book with a recording goes on from the page you are on, and the page follows the voice. Without one, "Listen" shows where to get an audiobook: free from LibriVox, or in the shops you use. The phone can also read the book aloud, or your server with an AI voice ([give the server voices](#give-the-server-voices)). Comics, scanned pages and books locked by a shop have no text to read: without an audiobook to get, "Listen" is grey and says why. PDFs need Android 15.
- Turning a page while the voice reads leaves the voice where it is. "Back to the voice" returns to it.
- Look, font and page width are under Aa. On an unfolded phone there are two pages. Change that for one evening, for one book, or for all in Settings, Page.

## Go on from another device

Your place, notes and finished books go to every server that can keep them, when there is a connection. When another device is further, the app asks before it moves. To look yourself, open the menu of the book and choose "Check other devices".

- BookDuet's own server keeps a place for each device, also for books that are only on your phone. Two BookDuet phones need it to tell each other that a finished book was opened again.
- With BookDuet's own server the histories you brought, your taste, your stars and "Not my taste" are the same on the phone and on the website, wherever you change them. "Sync reading stats" on the page of the server in Sources turns that off.
- Audiobookshelf, Komga, Kavita and Calibre keep one place for each book: the last.

## Find the next book

- **Mine**, where Discover opens, needs no internet. It suggests from what you have.
- With a BookDuet server there are also other books, bestsellers and prices.
- **The score** under a cover is one number out of 5, from all sites you use, with how many people rated the book. A 4.6 from ten thousand readers comes before a 5.0 from three. How a book is read has a score of its own and never changes the book's.
- Without a server the app asks two open sites itself, Open Library and FantLab, once you say so in the Library. A server asks more, also about books that are only on your phone. "Not rated" means that every site was asked and nobody has rated the book there. Change all this in Sources, Ratings.
- Sites without an official way in, such as Goodreads, Amazon and LiveLib, need a server and are off until you turn them on. The app says what that means.
- To say what you like, open More, Your taste. "Not my taste" keeps a book out of suggestions without removing it.

On the website, Home has the book you were in, your week and the goal of the year, suggestions, bestsellers and more. "Arrange" says what is there and in which order: drag a part, take it away, or add another. The website keeps an arrangement of its own, and "Copy the arrangement of my phone" takes over the one you have there. The pages for keeping the library, such as the drop folder and the jobs, are under Manage, at the bottom of the sidebar.

On the website, Discover opens at For you, which suggests books and says why. It also has the bestsellers of a country, the best rated books and authors, and books that are free. "Want to read", "Already read" and "Not for me" work there for books you don't have. A library can be sorted by "Readers' score" and filtered by it. Settings, Ratings turns scores off for you, and lets the owner of the server choose the sites.

## Bring your history

More, Your taste, Bring my history takes the files that Goodreads, StoryGraph, Kindle, Audible and others give you, and public profiles of LiveLib and FantLab. You see what was found before anything counts, and can untick books you bought but didn't care for. What stays ticked shapes suggestions and is in your reading stats: when you finished a book and, from Kindle, how long you read. Books you don't have count too. Bring a newer file at any time: it replaces the older one and keeps your choices. An import can be undone.

The website does the same in My taste, Bring my history, and reads Hardcover and FantLab by a key or a name. My reading there shows what you read here, on your phone and before, as one: by week, month, year or all time, and every finished book. A book you read on paper is added under Finished.

Amazon sends its file days after you ask for it. The app takes you to the right page and can remind you.

## Keep it safe

- Settings, Back up and restore saves notes, history, taste and settings to a file, or every night to your BookDuet server. Books and passwords aren't in it.
- What leaves the phone, and when, is in Settings, Privacy. There is no advertising and no tracking.

## Run the server

It needs Docker. From a copy of this repository:

```bash
docker build --build-arg APP_VERSION=$(git describe --tags --exact-match 2>/dev/null || git rev-parse HEAD) -t bookduet .
```

Then follow [BookOrbit's steps](../../README.md#quick-start-docker) with `bookduet` as the image. Set `BOOK_REQUEST_ENCRYPTION_KEY` too: without it the server can't keep the key of a site such as Hardcover.

To reach the server from outside your home, a private network such as Tailscale is the simplest way.

### Drop books in

The server has one folder for everything new: `drop` in its data folder. Copy ebooks and audiobooks there, single files or folders, in any mixture. A minute after the last file has arrived, each is filed in your library:

- An audiobook goes to its ebook, also when the two spell the title differently. Open the book and press Play.
- When the server isn't sure, the audiobook becomes a book of its own, which plays at once, and the owner is asked whether the two are the same: Drop folder, in the sidebar of the website.
- A second copy, a file that can't be opened and one that its shop has encrypted stay in the folder. The same page says so. If the second copy is another reading that you want too, choose Keep both for it in the Library Dock.

Nothing is deleted or written over. The library must keep a folder for each book, and the server must be allowed to write to it, and to the drop folder. With more than one such library, choose one on the page. To have the folder somewhere else, mount it into the container and set `BOOKDUET_DROP_PATH` to it. It can't be inside a library.

### Give the server voices

BookDuet's own server has six Russian and nine English voices, and seven better English ones that need a graphics card or a Mac. Start it together with `docker-compose.voices.yml`:

```sh
docker compose -f docker-compose.yml -f docker-compose.voices.yml up -d
```

The first start downloads 1 GB. The voices need 4.5 GB of memory and no graphics card, and no text leaves your server. The app sends it one sentence after another, so the voices also read books that are only on your phone.

With an NVIDIA card and its [Container Toolkit](https://docs.nvidia.com/datacenter/cloud-native/container-toolkit/latest/install-guide.html), add `-f docker-compose.voices-gpu.yml` before `up`. That downloads 5.2 GB more, and takes 7 GB of the card's memory while a voice reads.

A Mac with an Apple chip in the same network can read them instead. It needs 12 GB of free memory while a voice reads, and 6 GB of disk. The server reaches it through SSH, with a key that opens the voices and nothing else:

1. On the Mac, turn on System Settings, General, Sharing, Remote Login.

2. On the server, in BookDuet's folder, make the key and note who the Mac is. Compare what the last line shows with `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` on the Mac.

   ```sh
   mkdir voices-mac
   ssh-keygen -t ed25519 -N '' -C '' -f voices-mac/key
   ssh-keyscan -t ed25519 192.168.1.20 > voices-mac/known_hosts
   ssh-keygen -lf voices-mac/known_hosts
   ```

3. On the Mac, in Terminal, with what is in `voices-mac/key.pub`:

   ```sh
   curl -L https://github.com/bookduet/bookduet/archive/refs/heads/main.tar.gz | tar -xz --strip-components 2 bookduet-main/workers/bookduet-mac
   bash bookduet-mac/install.sh
   bash bookduet-mac/install.sh allow 'ssh-ed25519 AAAA...'
   ```

4. In the server's `.env` say how to log in to the Mac, `VOICES_MAC=me@192.168.1.20`, and add `-f docker-compose.voices-mac.yml` before `up`.

The voices start when you log in to the Mac, so after a restart somebody has to. They run only while it is awake. `install.sh` run again installs a newer version, and `install.sh remove` takes everything away.

With both a card and a Mac, add both files and say in `.env` which is asked first: `VOICES_GPU_URL=http://voices-gpu:8080,http://voices-mac:8090`. The other one is asked when the first can't.

#### Russian stresses

Some Russian words are said in two ways, as за́мок and замо́к. A language model on your network can choose by the meaning of the sentence. It takes a program that answers as OpenAI's API does and can answer without thinking first (`reasoning_effort`). We tried Qwen4 35B in Splash, which needs a computer with 32 GB of memory or more; there `STRESS_JUDGE_PRIORITY=background` lets others ask first. In `.env`:

```
STRESS_JUDGE_URL=http://192.168.1.30:11434
STRESS_JUDGE_MODEL=the name of the model
```

It gets the sentences with such words, so use a computer of your own. For a model on the Mac with the voices, add its port to the key, `install.sh allow 'ssh-ed25519 AAAA...' 11434`, and write `STRESS_JUDGE_URL=http://voices-mac:8091`, and `STRESS_JUDGE_PORT` when the port isn't 11434.

What the model is sure of is right from the start. For the rest, press "Words" beside a book on the page "Made with a voice": choose how a word is said, and the sentence is made again. Without a model the voice chooses every stress itself.

#### The voices on the website

On the server's website, Settings, AI voices, you can hear them, choose which ones the app offers, add more English ones, leave whole books to the night and say how much sound is kept.

A chapter is made while you listen. To have all of a book made ahead, open "AI voice" from "Listen with" and choose "Make the whole book". It goes on without your phone, and can come to it on Wi-Fi. On the server's website, "Made with a voice" shows how far each book is, and lets you stop it or take its sound away. "Add a book" there, or "Make with a voice" on a book's own page, has any EPUB, FB2, AZW3 or MOBI of the library made; the app shows it as ready too, once it has the same file. "Listen" plays a book that is ready in the browser, which keeps its own place in it. "Only at night" means 1:00 to 7:00 by the server's clock: set `TZ` in `.env`.

When the voice says a word wrong, hold a finger on it on the page and choose "Said wrong". Choose another reading, or write the word as it sounds. The voice says it so from then on, in this book or in all of yours, also in what was made ahead. The website lists your corrections under "Made with a voice", where you can take them away again.

A server of either kind can also use any speech service that speaks OpenAI's audio API, such as [Kokoro-FastAPI](https://github.com/remsky/Kokoro-FastAPI). On the server's website open Settings, Admin, Text-to-Speech:

1. Choose "Add provider" and give the address of the service, for example `http://kokoro:8880/v1`.
2. Choose "Manage voices" and add each voice with its language. The app offers a voice only for books in that language.

## Something is wrong

More, Help and about, Report a problem shows what would be sent before you send it.
