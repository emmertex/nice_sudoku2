# Nice Sudoku 1.8.0: Advanced Lessons and Personal Practice

Release for 2026-12-25.

## What changed

| Area | Behaviour in 1.8.0 |
|---|---|
| Lessons | Six reference entries are now full courses: Hidden Triple, Naked Quadruple, Hidden Quadruple, Swordfish, Skyscraper, Two-String Kite. Lessons on triples and fish also say how to tell similar techniques apart |
| Practice positions | Six per course instead of four |
| Practice session | Three, five or ten questions: recommended, from a family, or from chosen techniques. Each says why it was chosen. Free practice and mixed review are still there |
| Recognition | Optional. The technique's name is hidden until the player has picked it from three or four choices, or revealed it |
| Reviews | Exercises come back after 1, 3, 7 and 14 days, or on the next day after help or a wrong answer |
| My practice | Tried, solved alone, due and last practised, in total and by technique. A session can be resumed or discarded, and progress reset after confirmation |

Screenshots: [link and fish lessons, near miss](docs/release-1.8.0/lessons.png), [setup, recognition, feedback, summary, My practice](docs/release-1.8.0/practice.png), [wide windows, landscape, forced colours](docs/release-1.8.0/wide.png).

## Lesson coverage

| | 1.7.0 | 1.8.0 |
|---|---|---|
| Guide entries | 35 | 35 |
| Interactive courses | 10 | 16 |
| Worked examples | 10 | 16 |
| Exercises to practise | 40 | 96 |

- All 62 added positions come from bundled puzzles by Emmertex, named on screen. There were enough, so no teaching puzzle had to be made up, and no outside content was used.
- Swordfish has positions by rows and by columns. The worked example occupies six of the nine intersections. Skyscraper appears in both orientations, and the Two-String Kites use six different boxes in seven positions.
- Every new course has a near miss on a real board, for example a third line with one place too many, or a cell that sees only one free end of a kite.
- Every position passes `problemsOf`, a separate pattern check, and StormDoku's full search on the same pencil marks, for **each** accepted answer. One candidate for Hidden Triple was dropped because StormDoku named it differently.
- `exercises.json` from 1.7 is unchanged, byte for byte. Additions are in `exercises-2.json`. Both are frozen by SHA-256. The 861 puzzles, the daily rules and their digest are unchanged.

## How reviews are scheduled

| Attempt | Result |
|---|---|
| Solved alone on 1 March, then alone each time it was due | Due on 2, 5, 12 and 26 March, then every 14 days |
| Wrong answer first, Show why or Reveal before the answer | With help. Due the next day, and the intervals start again |
| Solved a second time on the same day | Nothing changes |
| Revealed, then solved from scratch on the same day | Still with help |
| Due three weeks ago | Still due. Nothing is lost |
| Clock set back, then forward again | The interval does not grow twice for one date |
| Show why after a correct answer | Still solved alone |

A session takes first what needed help, then what is due, then positions not seen yet, preferring techniques that needed help. It varies techniques where it can and uses no board twice. Without any history it starts with Naked Single and Hidden Single. If too few positions are left, it offers a shorter session. The date and the tie breaker are arguments, so the choice is the same all day. After a session, the suggested lesson is the first technique that needed help, otherwise the first lesson not viewed yet.

## Records, upgrade and rollback

- New keys: `nice_sudoku_practice_<exercise ID>`, `nice_sudoku_practice_session`, and `nice_sudoku_unreadable_practice_session` for a session that could not be read. The 1.7 records keep their format. The recovery export includes all of them.
- There is one record per exercise and one unfinished session, not a list of attempts.
- An outcome is counted once: repeated taps, a refresh, undo, a language change or a second tab add nothing. A reset in any tab ends sessions elsewhere, and old answers do not come back.
- Exercises tried in 1.7 have a date but no result. They are due from the day after that date, and no success is made up.
- **Tested with the real 1.7.0 build:** upgrade, rollback, upgrade again. Games, results, bookmarks, statistics, learning records, reviews and the unfinished session survived. 1.7 reports no damaged records.

Limits of a rollback: 1.7 does not show sessions, reviews or the six new courses' progress. What is practised there comes back for review the day after, because 1.7 does not say how it went. A reset made in 1.7 also ends the reviews and the session of 1.8.

## Verification (2026-12-25)

| Check | 1.8.0 | 1.7.0 |
|---|---|---|
| `:backend:test` | 82 passed | 81 |
| `:shared:jvmTest` | 74 passed | 48 |
| `:shared:jsBrowserTest` | 70 passed | 48 |
| `:web:jsBrowserTest` | 148 passed | 127 |
| Total | **374 passed**, none failed or skipped | 304 |
| `scripts/test_browser_workflows.mjs`, with a local backend and the 1.7.0 build | **64 scenarios passed**; the 2 page-error checks, one for each part, found nothing | 51 |
| `scripts/check_resources.py` | 861 puzzles, 112 exercises, schedule, translations, lessons and release references passed | 50 exercises |
| `scripts/check_hint_keys.py` | 0 errors, 16 warnings | 16 |
| `scripts/test_service_worker.cjs`, `bash -n`, `git diff --check` | Passed | |

The release checks used Java 17 and two concurrent browser suites.

The review reproduced three bugs and added regression tests for each. Start and Discard now check the stored practice session before acting, so an older tab cannot use a stale button to replace or discard a newer session. Loading release notes no longer redraws the first-run buttons while a player is choosing a style. The browser test clicks without an artificial delay. Two groups of 48 exercises keep the full solve-through test within the per-test timeout.

Concurrent hint requests exposed a failed SQLite cache write. The backend now stores each response in one atomic write. A test with eight writers checks both unique and repeated requests. All eight hint scenarios passed again against a fresh cache with no backend warnings or errors.

New scenarios cover a session with help, a skip and the summary; recognition with the keyboard alone, including a search for leaks of the name; two tabs, a reveal and a reset; damaged records and full storage; every new screen in all 11 languages; a session offline with a reload; returning to the same step of a hint; touch; and the new screens in four themes at 320×568, 390×844, 844×390, 768×1024, 1366×768 and 1920×1080, with 200% text.

Screenshots were looked at for each theme and size, but not every single one. That led to one fix: the lines of a Skyscraper or Two-String Kite ran across digits and are now behind them. The practice keypad reserves room above the digit for the selection mark at 200% text size.

| Size | 1.8.0 | 1.7.0 |
|---|---|---|
| `web.js` | 998,993 bytes (277,592 gzipped) | 939,085 (261,030) |
| Exercises, fetched when Learn opens | 41,827 + 54,324 bytes (24,692 gzipped) | 41,827 (10,847) |
| English lesson texts, fetched when Learn opens | 11,685 bytes | 6,977 |
| English app texts, fetched at the start | 126,381 bytes | 119,369 |

### Emulated only, or not verified

- Everything ran in a headless Chromium browser on Linux. Phone sizes, touch, 200% zoom, forced colours and reduced motion were **emulated**.
- **No physical phone, no Firefox or Safari, and no screen reader** was used. Names, roles, focus and announcements were checked in the DOM only.
- The new texts were translated by AI and have not been reviewed by native speakers.
- The production nginx and Docker setup was not run.

## Known limitations

- The review intervals are a simple starting policy, not fitted to any data.
- Recognition offers only techniques that have a course, and only those that can be proved not to apply. So some questions have three choices instead of four.
- Hints in a game still need the backend. Lessons, sessions and reviews do not.
- Records do not move between devices, and clearing the site's data deletes them.

## Release checklist

- [x] Version is 1.8.0 in `AppUtils.kt`, `index.html`, `service-worker.js` and the changelog
- [x] Automated tests, production build and browser scenarios pass
- [x] Upgrade from 1.7.0, rollback and a second upgrade tested
- [x] Run the Gradle tests once with Java 17
- [x] Review the release changes
- [ ] Try a session on a real iPhone and Android phone
- [ ] Try recognition and the summary with VoiceOver or TalkBack, and NVDA
- [ ] Have native speakers look over the new texts
- [ ] Deploy to production
