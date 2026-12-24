# Nice Sudoku 1.7.0: Learn and Practise Techniques

Release for 2026-12-24. Production deployment is a separate step.

## What changed

| Area | Behaviour in 1.7.0 |
|---|---|
| Learn | A searchable guide to 35 techniques by difficulty and family, with an introduction to the basics. Open it from the menu, Help, a hint, or with **L**, in every play style |
| Lessons | Ten techniques, each in five steps on a real board: what to look for, the pattern, why it works, a common mistake, the move |
| Practice | Four positions per technique. Choose, review, submit; then Try again, Show why, Reveal or Another example. Mixed review covers techniques already looked at |
| Step-by-step hints | Optional, off unless chosen in Settings: area, technique, pattern, move. Apply appears only with the move, and one Undo takes it back |
| Failed hints | Offline, timeout, rate limit, other failures and "no hint found" are told apart, with a retry button. Nothing is repeated automatically |

Screenshots: [lessons and practice](docs/release-1.7.0/lessons.png), [step-by-step hints](docs/release-1.7.0/hints.png), [wide windows and forced colours](docs/release-1.7.0/wide.png).

## Lesson coverage

Lessons and exercises: Naked Single, Hidden Single, Pointing, Claiming, Naked Pair, Hidden Pair, Naked Triple, X-Wing, XY-Wing, XYZ-Wing. The other 25 techniques have a short reference entry and are marked as having no exercises.

## How the exercises were verified

- 50 positions, five per technique: one worked example and four to practise. All come from bundled puzzles, each named on screen.
- An independent rule checker (`PatternFinder`) confirms that the pattern is present, every target candidate exists, the moves follow from it, and the solution survives. Where several patterns would answer a question, the question names the house or digit, or all valid answers are accepted.
- StormDoku confirms each position on the same pencil marks, with its full search rather than the ten hints the app lists.
- The file is frozen by a digest. Catalogue IDs, givens, the daily schedule and its digest are unchanged.

## Learning records

| Record | Meaning |
|---|---|
| Viewed | The example was followed to its last step. It says nothing about mastery |
| On your own | The first submission on a fresh exercise was correct, without help |
| With help | Solved after a wrong answer, Show why or Reveal, or on another try the same day |

## Storage, upgrade and rollback

- Each exercise has its own key, `nice_sudoku_learn_<exercise ID>`, so tabs do not overwrite each other. Unreadable records are kept and reported. The recovery export includes all of them.
- Learning progress and statistics are cleared separately, each after confirmation.
- Practice has its own board. The game is saved and paused when Learn opens, and resumes only if it was running.
- **Upgrade from 1.6.0 and rollback were tested with its real build.** Games, results, bookmarks and learning records survived both ways.
- After a rollback, 1.6.0 cannot undo a hint that was applied as several changes: from reading its code, Undo drops that entry and leaves the board as it is. Hints of one change can be undone. The upgrade scenario covers whichever kind the solver offers first, so the several-change case was not run in 1.6.0.

## Verification (2026-12-24)

| Check | 1.7.0 | 1.6.0 |
|---|---|---|
| `:backend:test` | 81 passed | 80 |
| `:shared:jvmTest` | 48 passed | 23 |
| `:shared:jsBrowserTest` | 48 passed | 26 |
| `:web:jsBrowserTest` | 127 passed | 108 |
| Total | **304 passed**, none failed or skipped | 237 |
| `scripts/test_browser_workflows.mjs`, with a local backend and the 1.6.0 build | **51 scenarios passed**, and no uncaught page errors | 39, counting the page-error check |
| `scripts/check_resources.py` | 861 puzzles, 50 exercises, schedule, translations, lessons and release references passed | 861 puzzles |
| `scripts/check_hint_keys.py` | 0 errors, 16 warnings | 16 |
| `scripts/test_service_worker.cjs`, `bash -n`, `git diff --check` | Passed | |

Final verification used Java 17 and the production bundle with a freshly built local backend. The browser suite ran in two parts (`SHARD`), each with its own page-error check. The previous build came from the v1.6.0 tag.

Four additional tests failed before the review fixes and passed afterwards. Escape now leaves the lesson without closing the underlying hint explanation. Number keys use the directly focused practice cell. Applying a hint requires the currently selected match. An answer revealed in a second tab no longer earns independent credit in an already open exercise.

The new scenarios cover a single, a multi-target elimination and a wing from lesson to independent solve; entering from library and daily games and comparing what is stored; offline use, two tabs, a language change, failed hint requests and the keyboard alone. Layout was run at 320×568, 390×844, 844×390, 768×1024, 1366×768 and 1920×1080 in all four themes, paired with English, German, Arabic and Russian. Text contrast in Learn is at least 4.5:1 in every theme; gradients are not accounted for.

A selection of the screenshots was looked at for each theme and size, not every one. That led to a stronger highlight for the area of a hint and visibly dimmed buttons in forced colours.

### Emulated only, or not verified

- Everything ran in a headless Chromium browser on Linux. Phone sizes, touch, 200% zoom, forced colours and reduced motion were **emulated**.
- **No physical phone, no Firefox or Safari, and no screen reader** was used. Names, roles and announcements were checked in the DOM only.
- The new texts were translated by AI and have not been reviewed by native speakers.
- The production nginx and Docker setup was not run.

## Known limitations

- The pattern step of a hint is skipped where the app cannot confirm the pattern itself. The hint says so and goes on to the move.
- Hints in a game still need the backend. Lessons and practice do not.
- With four positions per technique, a frequent player will meet them again.
- Learning records do not move between devices, and clearing the site's data deletes them.
- At 320 px, some German and Russian labels under the game's tool buttons break inside a word.

## Release checklist

- [x] Version is 1.7.0 in `AppUtils.kt`, `index.html`, `service-worker.js` and the changelog
- [x] Automated tests, production build and browser scenarios pass
- [x] Upgrade from 1.6.0 and rollback tested
- [x] Review the diff and commit
- [ ] Try a lesson and an exercise on a real iPhone and Android phone
- [ ] Try Learn and step-by-step hints with VoiceOver or TalkBack, and NVDA
- [ ] Have native speakers look over the new texts
- [ ] Deploy to production
