# Development and verification

Use Java 17 to run the Gradle wrapper. Node/Yarn used by the Kotlin build are managed by Gradle. A local Chrome/Chromium executable is needed for browser tests. For example on this workstation:

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export CHROME_BIN=/usr/bin/chromium
./gradlew :backend:test :shared:jvmTest :shared:jsBrowserTest :web:jsBrowserTest :web:jsBrowserProductionWebpack
python3 scripts/check_hint_keys.py
python3 scripts/check_resources.py
node scripts/test_service_worker.cjs
bash -n prod.sh deploy.sh scripts/serve_local.sh
```

The first run may download test dependencies; add `--offline` only after the required dependencies are cached. `scripts/check_syntax.py` is a legacy brace-counting helper, not a compiler or substitute for these tests.

### Browser workflows

`scripts/test_browser_workflows.mjs` drives the production bundle in a headless browser: number entry, switching and refreshing games, completion, Next Game, reset, import, hints, offline play, the first-run choice and play styles, keyboard focus and accessible names, swipes, hint placement and diagram alignment, lessons and practice, practice sessions with recognition, looking back at a solve, step-by-step hints and failed hint requests, daily puzzles across midnight and time zones, statistics, bookmarks, all languages, and layout at six sizes in all themes. It needs Node 22 or later and no packages, serves the build on a free port, and uses a throwaway browser profile.

```sh
./gradlew :web:jsBrowserProductionWebpack
CHROME_BIN=/usr/bin/chromium node scripts/test_browser_workflows.mjs          # all scenarios
CHROME_BIN=/usr/bin/chromium node scripts/test_browser_workflows.mjs import   # only matching ones
```

The hint scenarios need a backend (`./gradlew :backend:run`, or set `BACKEND_URL`) and are reported as skipped without one. `SHARD=1/3` runs one of three equal parts; the parts can run at the same time. Do not run more than three at once, each with a backend of its own on another `PORT`: StormDoku searches use a lot of processor time, and with six parts hint scenarios ran into their ten-second limit. Set `SCREENSHOT_DIR` to keep a screenshot of every size and theme. Set `PREVIOUS_BUILD` to a folder with the served files of the previous release (its `productionExecutable` and `processedResources/js/main` merged) to also test the upgrade and a rollback with that version. `scripts/fixtures/storage-1.5.0.json`, `storage-1.6.0.json`, `storage-1.7.0.json` and `storage-1.8.0.json` are what real builds of those versions had stored, and are checked every time. `STORAGE_OUT` makes the upgrade scenario write such a file for the version in `PREVIOUS_BUILD`.

### Game screen layout

`GameLayout.kt` is the only place that decides where the parts of the game screen go and how large the board is. It measures the window and the controls as laid out, sets classes and custom properties on `.game`, and `view/GameStyles.kt` has a rule for each outcome. Do not add size queries for the game screen to the stylesheet. `BoardGeometry` holds the proportions of the board; the CSS and the chain diagrams both use it, so change them there. Icons are inline SVG in `view/Icons.kt` and need no caching.

Text that screen readers should hear goes through `announce()`, whose live region sits outside `#app` because every render replaces what is inside. Buttons need a `data-key` to keep focus across renders.

### Daily puzzles

`DailySchedule.kt` turns a civil date into the ID of a bundled puzzle. It uses the date and constants only, so every device agrees without a server.

Version 1 starts on Monday 2026-11-30. The levels are Monday Beginner, Tuesday Easy, Wednesday Medium, Thursday Tough, Friday Hard, Saturday Expert, and Sunday alternately Diabolical and Tough. Each level steps through its puzzle numbers with a stride that has no common factor with their count, so every puzzle is used once before any returns, which takes at least 420 days.

**Published dates must keep their puzzles.** Never renumber, change or remove a bundled puzzle, and never edit a released rule. New puzzles may be added at the end of a category; the counts in the rule are frozen, so they change nothing until a new rule uses them. To change the schedule, append a rule that starts on a future Monday. `DailyScheduleTest` holds fixed dates with their IDs, and `scripts/check_resources.py` a digest of the boards. If either fails, fix the change, not the check.

A date is always the player's local one. `systemToday()` in `LocalCalendar.kt` is the only place that reads the clock for it; everything else works in whole days with `CivilDate`. `SudokuApp.today` can be replaced in tests.

### Results, bookmarks and storage

Everything is in `localStorage`, under these keys besides those of 1.5:

| Key | Content |
|---|---|
| `nice_sudoku_daily_game_<date>` | The save of one daily puzzle, with ID `daily_<date>` and the library puzzle in `boardId` |
| `nice_sudoku_result_<save ID>#<attempt>` | One completed attempt (`GameResult`), written once |
| `nice_sudoku_history_state` | Format version, how often statistics were cleared, and whether older games were taken over |
| `nice_sudoku_bookmark_<puzzle ID>` | A bookmark |
| `nice_sudoku_show_streak` | Preference |

- `completeAttempt` in `GameController.kt` is the only caller that records a new result, at the moment `saveCurrentState` finds the board solved. The result is stored before the game. The key names the attempt, so a repeat finds it there and changes nothing, in any tab. Only a confirmed restart, or a deleted save, leads to a new attempt number.
- `PlayHistory.importFinishedGames` takes over games finished in earlier versions. It can be interrupted and repeated, and it invents no dates.
- Clearing raises the generation first and deletes afterwards. Results of an older generation never count, even if the deletion was cut short.
- `PlayResults.kt` has all calculations, without storage or clock.
- New fields in `SavedGameState` and `GameResult` need defaults, so that older data can be read.

### Learn and practice

| Part | Where |
|---|---|
| Technique IDs, levels, families, and the solver names that map to them | `shared/.../domain/learn/TechniqueCatalog.kt` |
| Finding a pattern on a board, independently of StormDoku | `Patterns.kt` (`PatternFinder`) |
| Exercise format, near misses and `problemsOf`, which checks a position | `Exercise.kt` |
| Judging an answer, one exercise at a time, mixed review | `Practice.kt` |
| When an exercise is due, choosing the questions of a session, choices for recognition | `Review.kt` |
| Screen, texts, loading, records | `web/.../LearnScreen.kt`, `LearnController.kt`, `LearnTexts.kt`, `LearnLibrary.kt`, `LearnProgress.kt` |
| Session setup, questions, summary, My practice, and their records | `web/.../PracticeScreen.kt`, `PracticeLog.kt` |
| Positions and lesson texts | `web/src/jsMain/resources/learn/` |

- Names, summaries, questions and feedback are `ui` texts in the language files. The longer lesson texts are in `learn/<language>.json` and are fetched only when Learn opens. All of these files are in the service worker's list, so they work offline.
- Technique and exercise IDs are stored in players' browsers. Do not rename or reuse them. When the solver gets a new technique, add it to the catalogue; a test fails if a bundled puzzle names one that is missing.
- Text and board are both derived from the same pattern. Do not write cells or digits into lesson texts; use the placeholders that `patternValues` fills.

**Exercises.** The positions are in `learn/exercises.json` (50, from 1.7) and `learn/exercises-2.json` (62, from 1.8). Both are frozen: `BundledExercisesTest` and `scripts/check_resources.py` compare their SHA-256, because records in players' browsers refer to the IDs. Add positions in a further file, `exercises-3.json`, and list it in `LearnLibrary.kt`, `ExerciseSolverTest`, `BundledExercisesTest`, `service-worker.js`, `check_resources.py` and `test_service_worker.cjs`.

The generator only ever adds. It reads the published files, keeps their IDs, does not use a puzzle twice for one technique, and writes the additions alone:

```sh
./gradlew :shared:generateExercises -PdryRun                          # to a temporary file under shared/build
./gradlew :shared:generateExercises -PoutputFile=/tmp/exercises-3.json
./gradlew :shared:generateExercises -PdryRun -PbuildOn=1              # repeat how exercises-2.json was made
```

A position is kept only if `problemsOf` finds nothing wrong: the pattern is there, its effects follow from it, the solution survives, and the question has no second answer that is not accepted. `ExerciseSolverTest` in the backend confirms every accepted answer of every position with StormDoku on the same pencil marks, using its full search rather than the ten hints the app lists. A position that StormDoku names differently is replaced, not excused in the test.

**Reviews.** `reviewAfter` in `Review.kt` holds the whole policy, without storage or clock. An independent success brings an exercise back after 1, 3, 7, then always 14 days. After help or a wrong answer it starts again on the next day. The interval grows at most once for each exercise and date, also if the clock is set back. `suggestExercises` chooses the questions: what needed help, what is due, unseen positions of a technique that needed help, other unseen positions. It takes the date and a tie breaker as arguments, so the same records give the same questions all day. The ordinary hint button, opening a lesson and speed play no part.

**Recognition.** `recognitionChoices` offers three or four techniques of which exactly one is right. `PatternFinder` must prove that the others do not apply to what the question names. Until the technique is recognised or revealed, no text, label or mark on the page may name it; a browser scenario looks for leaks.

**The game while Learn is open.** Practice uses `PracticeSession` only. It never touches `GameEngine`, `currentGame` or `PlayHistory`. `openLearn` saves and pauses the game, and `leaveLearn` resumes it only if it was running. Both go through the same code as pausing, so newer progress from another tab wins.

**Records.** These keys are separate from the statistics, and neither reset touches the other:

| Key | Content |
|---|---|
| `nice_sudoku_learn_<exercise ID>` | Viewed, solved alone, solved with help, last day tried |
| `nice_sudoku_learn_state` | How often learning progress was reset |
| `nice_sudoku_practice_<exercise ID>` | When the exercise is due again (`ReviewState`), one record for each exercise |
| `nice_sudoku_practice_session` | The unfinished session, with the outcome of each question |
| `nice_sudoku_unreadable_practice_session` | A session that could not be read, kept for the recovery export |
| `nice_sudoku_progressive_hints` | Preference for step-by-step hints |

The practice keys are separate because 1.7 drops unknown fields when it rewrites its records, and reports every key under `nice_sudoku_learn_` that it does not know as damaged. Each practice record carries the generation of `nice_sudoku_learn_state` and counts only while the two are equal. So a reset ends all of it, also one made in 1.7 or in another tab. What 1.7 recorded has a last day but no result; `knownReview` treats it as due on the day after that and invents nothing.

### Looking back at a solve

**Recording.** `saveCurrentState` in `GameController.kt` is the one place through which every change of the board goes. It hands the board to `ReviewStore.record` with the kind of change. `Recording` (`shared/.../domain/review/Timeline.kt`) compares it with the last recorded board and adds the difference, so undo, corrections and changes of many cells need no special cases, and nothing is taken from the undo history. A save that changes nothing on the board, such as a selection or the clock, adds nothing.

A `Timeline` holds the givens, the board at the start, and events as compact text: `M` move, `U` undo, `A` hint applied, `R` notes replaced, `Q` hint requested, `S` hint shown. Each changed cell is stored with its value before **and** after, so replay works in both directions and `Replay.of` can refuse a timeline in which any value does not fit. It does not say when a move was made; `savedAt` is only the time of the last save, for the order. If the last recorded board is not the board that is open (played on in another version, or a recording that began late), the recording starts again and is marked `partial`. A timeline that reaches `MAX_EVENTS` is marked `cut`.

| Key | Content |
|---|---|
| `nice_sudoku_timeline_<save ID>#<attempt>` | Recording of an unfinished game. At most 20 |
| `nice_sudoku_review_<save ID>#<attempt>` | A finished one. At most 10, written once for each attempt |
| `nice_sudoku_record_solves` | Preference. Recording is on if it is missing |

- Together these take at most 300,000 characters (`ReviewStore.MAX_SIZE`). Beyond that, the oldest go first. A solve needs three steps to be kept.
- Every write of the app goes through `store` in `ReviewStore.kt`. If storage is full, it gives up reviews, then recordings, oldest first, and tries again. So a game is never lost for a review. Use `store` for new keys as well.
- Turning recording off deletes the recordings of unfinished games. Reviews stay until they are deleted under Progress. Neither touches a save or a result, and clearing the statistics does not touch reviews.
- A timeline that is damaged, or has a newer `version`, is not opened and not overwritten. Progress counts it and can delete it.
- The recovery export takes every key that starts with `nice_sudoku_`, so it includes timelines. Links and puzzle exports are made from the board and never contain any. There is no import for them: to restore one, put the value back under its key. To reset, use "Delete all reviews" and turn recording off and on.

**Moments.** `Coach` (`Coach.kt`) goes through the positions one `work()` at a time; `ReviewController.kt` calls it in slices of 12 ms after the screen has been drawn. It looks with `PatternFinder` for the sixteen techniques that have a course, on candidates made from the digits alone: notes are the player's own and prove nothing. It prefers positions where a hint was asked for, then entries that were changed later, then other steps that were possible, and gives at most three, each with a different technique where it can.

Every step needs a witness from `evidenceFor` (`Evidence.kt`), which works independently of `PatternFinder`: for a single, the filled cells that rule out each alternative; for the others, that every removed candidate leads to a contradiction inside the pattern when it is tried. The solution is used only to leave out positions with a wrong digit and to refuse a step that contradicts it, never as a reason. A puzzle that cannot be shown to have exactly one solution gets no moments. `CoachSweepTest` checks this on all 861 puzzles.

**The screen.** It draws from the `Replay` alone and does not touch the engine, the open game or its clock. Looking stores nothing. Practice from a moment is an ordinary session and is the only thing that is recorded; if a session is unfinished, also in another tab, the player is taken to that one.

`redrawReview` waits while a button or finger is down, because a redraw between press and release loses the click. Use the same check (`SudokuApp.pressing`) for other redraws that the player did not cause.

### Hints step by step

`SteppedHint` in `HintSteps.kt` decides what each step may say and mark. The pattern step exists only if `PatternFinder` finds a pattern on the current marks that leads to the solver's move. Otherwise it is skipped, because the solver does not say reliably which cells play which part. Before the last step the board gets no solver diagram, and `currentHintList` is empty, so hovering reveals nothing either.

`GameEngine.applyAsOneStep` joins several changes into one undo entry with `&`. A single change keeps the format of 1.6. `GameEngine.hintStatus` says what came of a search. Pausing or leaving ends a search in flight; hints that arrived stay until the board changes. Nothing is requested again without a click.

### Texts

Language files are in `web/src/jsMain/resources/languages`; the other modules link to that folder. Counted texts have one entry for each plural category of the language and are read with `localizedCount`. Dates, durations and plural rules come from the browser's `Intl`. `scripts/check_resources.py` checks that no language lacks a text, placeholder or plural form. `preloadLanguages` fetches the files before the app starts: synchronous requests do not reach the service worker, so without it there are no texts offline.

## Running the application

`./dev.sh` starts backend and webpack in tmux within the Nix shell. Webpack proxies `/api` and `/health` to port 8181. `./prod.sh` assembles production assets and starts an isolated foreground nginx through `scripts/serve_local.sh`, rather than a static Python server. Nginx must be installed (included in `shell.nix`). Local production listens on 8081 and proxies the backend on 8181. Both modes support language routes such as `/de/`.

For the deployed stack, use the existing `docker compose up -d --build` workflow. This review did not deploy to a public service.

## Proxy trust and solver capacity

Compose configures `TRUSTED_PROXY_ADDRS=web`, resolving the nginx container's address. Direct backend connections do not trust forwarded headers by default. Nginx overwrites the client-IP headers sent to the backend.

If another trusted reverse proxy terminates TLS upstream, mount a configuration file containing `set_real_ip_from <actual proxy address or CIDR>;` into `/etc/nginx/trusted-proxies/` in the web container. Use only the addresses of proxies under your control. Nginx then resolves `X-Forwarded-For` before forwarding the normalized client IP. Without this operator configuration, clients behind that upstream proxy intentionally share its address/bucket.

Expensive cache-miss solver operations run outside the request dispatcher, with two concurrent slots by default. Configure `SOLVER_CONCURRENCY` (1–16) if measurements justify it. Saturation returns HTTP 503 with `Retry-After`. This bounds concurrent work but does not forcibly interrupt a non-cooperative StormDoku search; hard per-search resource isolation remains a separate operational improvement.

## Icons and releases

`web/src/jsMain/resources/favicon.svg` is the artwork source. Run `python3 scripts/generate_icons.py` with Pillow and `rsvg-convert` installed to regenerate the PNGs, ICO, and separately padded maskable icon. No machine-specific checkout paths are embedded in the generator.

For a release, update `APP_VERSION` in `AppUtils.kt`, the changelog header, the bundle query in `index.html`, and the service worker's cache/versioned resource URLs together. `scripts/check_resources.py` checks consistency. The query change gets returning browsers past older immutable `/web.js` cache entries; nginx and the service worker now revalidate resources.

The response cache moved from `cache-v2.db` to `cache-v3.db` because hint identifiers changed from process-local UUIDs to deterministic match hashes. In 1.4.1 it moved again, to `cache-v4.db`, because wing explanations and highlighting changed. Old cache files are left intact but no longer replayed; they can be deleted once a rollback is no longer needed. Saved games retain their existing storage format; new placement history includes exact note state while legacy undo entries remain readable.
