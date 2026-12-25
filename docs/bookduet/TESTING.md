# Testing and review

## Run the checks

| Command                                                      | Checks                                             |
| ------------------------------------------------------------ | -------------------------------------------------- |
| `scripts/bookduet/check.sh`                                  | Everything below                                   |
| `scripts/bookduet/check.sh docs`                             | Paths in docs, structure rules, only our workflows |
| `scripts/bookduet/check.sh app-static app-lint app-test`     | The app: style, lint, tests, pictures of screens   |
| `scripts/bookduet/check.sh reader-page`                      | The reader's page in a browser                     |
| `scripts/bookduet/check.sh server-static server-test client` | The server and its website                         |
| `scripts/bookduet/check.sh server-database`                  | Our part of the server with a real database, in Docker |

GitHub runs the parts a pull request touches, and looks for secrets and missing licences.

## Write tests

- The test comes first. See it fail for the right reason, then write the code.
- Every change in behaviour comes with a test.
- Every screen has a drawing in [screens](screens/), and one end-to-end test compares the two: see below.
- Every screen has a picture test: `checkPictures("name") { Screen() }`. It compares dark, light, unfolded and large text with the approved pictures in the module's `src/test/screens/`.
- After an intended change, run `./gradlew recordRoborazziDebug` in `android/`, look at each changed picture, and commit it.
- Tests never call a live site. They use recorded answers without personal data.

## The drawings are the test

[screens](screens/) has a drawing of every screen, with a code such as `B2`. `screens.json` lists every element of each. `DrawingsTest` in [endToEnd](../../android/bookduet/app/src/endToEnd/) starts the whole app and checks that every text, cover, field, switch and choice is there, and that each tap does what the drawing says.

To build a screen:

1. Say in its area's file, such as `LibraryArea`, how to get to it, and what each tap that leads nowhere does.
2. Run it: `./gradlew :bookduet:app:testDebugUnitTest --tests '*.B2'` in `android/`. It lists what is missing.
3. Build the screen, its outermost part marked with `Modifier.drawn("B2")`, until the test passes.

- What a test finds in the phone or on the network is a `World`. The parts the drawings share are in [world](../../android/bookduet/app/src/endToEnd/kotlin/org/bookduet/app/world/).
- `World.files` are folders of files as Android gives them. Small books to put there, one of each format, are in [samples](../../android/bookduet/test-resources/samples/). On a phone, tests that need such folders are skipped.
- `differs` says where the app is right and the drawing isn't. It needs a good reason.
- `LightTest` goes through every drawing in the light look and checks the contrast of its texts. It takes long, so it runs only when asked: `./gradlew :bookduet:app:testDebugUnitTest -Plight --tests '*LightTest'`.
- The same tests run on a phone or an emulator, where the page and the player are real: `./gradlew :bookduet:app:connectedDebugAndroidTest`. Set it to British English, as the drawings are. Fold a phone that folds: the drawings are of a narrow one, and `UnfoldedTest` looks at the other. Names of these tests have no commas or apostrophes: Android can't run them.
- To change a drawing, edit `screens.py` or `screens_more.py` and run `python3 build.py` there.

## The samples are the contract

[api](api/) has a sample of what the app and the server say to each other. The app's tests read them. On the server, `api.e2e-spec.ts` in [bookduet](../../server/test/bookduet/) compares each answer with its sample and with the app's own `Messages.kt`: no field missing, none unknown. The sites it asks are in `sites.ts` there, with made-up books.

## Whether suggestions are any good

`worth.test.ts` in [taste](../../server/src/bookduet/taste/) hides the last fifth of what each reader read, and counts how much of it the first ten suggestions find again. A change to the weights in `mix.ts` must not find less. The readers there are made up. For real ones, download [goodbooks-10k](https://github.com/zygmuntz/goodbooks-10k), and in `server/` run `GOODBOOKS=<its folder> npx vitest run src/bookduet/taste/worth.test.ts`. On 268 readers it found 0.91 books for each, where the most popular books of their genres found 0.39.

## Review

Every pull request is reviewed before it is merged, by an agent that didn't write it. Give it the change, its purpose and this page, not your opinion of the change.

**The review stays within the change:** the changed lines and what those lines can break, such as code that calls them.

- An older problem nearby isn't a finding. If it's serious, it gets its own issue and doesn't hold up the merge.
- No requests for extra features, wider clean-ups or rewrites.
- A fix stays as small as the finding. A larger one becomes its own change.

What the change touches decides what to look for. Several rows can apply.

| The change touches                    | Look for                                                                                               |
| ------------------------------------- | ------------------------------------------------------------------------------------------------------ |
| Anything                              | Does it do what it says? Bugs, missing tests, broken structure rules, code that could be simpler       |
| A source                              | Terms of the site respected, failures and empty answers handled, no private data in logs or test files |
| Sign-in, keys, network, opening files | Leaked secrets, unsafe addresses, harmful or broken files                                              |
| Database or saved places              | Can anyone lose books, notes or their place? Upgrade, interrupted write, two devices at once           |
| Library or search                     | Speed and memory with 155,000 books                                                                    |
| Score or suggestions                  | The numbers, worked through by hand on a few books                                                     |
| Screens                               | Match with the drawing, large text, screen reader, unfolded, dark and light                            |
| Player or background work             | Calls, headphones pulled out, lost connection, battery, app closed by Android                          |
| Upstream code or an update            | Is the edit needed, small and listed in `FORK.md`? For updates: conflicts only                         |
| Docs only                             | Correct and short? Do the steps work when followed?                                                    |

- A finding names the place and what goes wrong, for example "wrong password twice, then the app hangs". Taste isn't a finding.
- Nothing merges with an open finding. Each is fixed, with a test that would have caught it where one is possible, or answered with the reason. The reviewer then checks only the fixes.
- At most about 400 changed lines, not counting tests, pictures and recorded answers. Split a larger change first.
- After each step of the plan, one review looks at what the step added as a whole: duplicate code, contracts that grew crooked, docs that no longer match.
