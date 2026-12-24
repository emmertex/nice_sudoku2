# Nice Sudoku 1.9.0: Looking Back at a Solve

Release for 2026-12-25.

## What changed

| Area | Behaviour in 1.9.0 |
|---|---|
| Win dialog | "Review this solve" below the results, if there is a recording of at least three moves. Next Game is still one action away, and nothing opens by itself |
| Progress | The last ten solves, by puzzle, attempt and date. Delete one or all |
| Moments | Up to three positions, each with its reason: a hint was asked for, the next entry was changed later, or another step was possible |
| Reveal | A question first, then the area, the pattern, the reason and the move, one at a time. It can be hidden again. What the player did next is told only at the end |
| Going through | A read-only board, one move back or forward, beginning and end. Notes are described in words |
| Learn | From a moment to the lesson, or to three practice questions on that technique, and back to the same place |
| Settings | Recording can be turned off |

Screenshots: [from the win to the move](docs/release-1.9.0/journey.png), [an assisted game in a wide window](docs/release-1.9.0/wide.png), [small, right to left, black on white, 200% text, forced colours](docs/release-1.9.0/themes.png).

The 861 puzzles, the daily schedule, 35 guide entries, 16 courses and 112 lesson positions are unchanged. There are no new dependencies, requests or telemetry.

## What is recorded

- Digits, notes, erasures, undone moves, hints asked for, hints shown and hints applied are recorded. So "asked for a hint" and "used a hint" are different things.
- Not recorded: selections, navigation, pauses, or when a move was made. A recording has the time of its last save and the date the puzzle was finished.
- Recordings stay in the browser. They are not part of links or puzzle exports. The recovery export does include them.
- A game that was under way before recording began, for example in 1.8, is labelled and shows only the rest. Games finished before 1.9 have no review.
- A changed cell is stored with its value before and after. A recording in which these do not fit together is not shown.

| Limit | Value |
|---|---|
| Finished solves | 10, the oldest go first |
| Recordings of unfinished games | 20 |
| All together | 300,000 characters (about 600 KB in browsers that store two bytes for each) |
| A solve without notes, measured on 14 puzzles | about 870 characters; many notes and corrections make it larger |

If the browser's storage is full, reviews are given up so that a game can be saved, never the other way round. Older results stay in the statistics.

**Recovery and reset.** The recovery export contains the keys `nice_sudoku_review_…` and `nice_sudoku_timeline_…`. "Delete all reviews" under Progress also removes damaged ones. Turning recording off drops the recordings of unfinished games. None of this touches games or results.

## What a suggestion rests on

The sixteen techniques that have a course are supported:

| Family | Techniques |
|---|---|
| Singles | Naked Single, Hidden Single |
| Locked candidates | Pointing, Claiming |
| Subsets | Naked and Hidden Pair, Triple and Quadruple |
| Fish | X-Wing, Swordfish |
| Links and wings | Skyscraper, Two-String Kite, XY-Wing, XYZ-Wing |

- Candidates come from the digits on the board at that moment. Notes are treated as the player's own and prove nothing.
- Each step has its own proof, separate from the search that found it: the digits that rule out the alternatives, or a contradiction inside the pattern if a removed digit is tried.
- The solution is used only to skip positions with a wrong digit and to refuse a step that contradicts it. It is never given as a reason.
- A puzzle that cannot be shown to have exactly one solution gets no suggestions, but can still be gone through.

## Records, upgrade and rollback

New keys: `nice_sudoku_timeline_<save>#<attempt>`, `nice_sudoku_review_<save>#<attempt>`, `nice_sudoku_record_solves`. No existing format changed.

**Tested with the real 1.8.0 build:** upgrade, rollback, upgrade again. The profile had finished and unfinished games, a daily challenge, a note, undo steps, results, a bookmark, lesson progress and an unfinished recognition session. A separate check loads what 1.8.0 had stored (`scripts/fixtures/storage-1.8.0.json`) two days later, with reviews due. All of it survived.

1.8 ignores recordings. If a game is played on there, 1.9 begins a new recording from that board and labels it, instead of guessing what happened in between.

## Verification (2026-12-25)

| Check | 1.9.0 | 1.8.0 |
|---|---|---|
| `:backend:test` | 82 passed | 82 |
| `:shared:jvmTest` | 105 passed | 74 |
| `:shared:jsBrowserTest` | 99 passed | 70 |
| `:web:jsBrowserTest` | 182 passed | 148 |
| Total, Java 17 | **468 passed**, none failed or skipped | 374 |
| `scripts/test_browser_workflows.mjs`, with a local backend and the 1.8.0 build | **80 scenarios passed**; the 3 page-error checks, one for each part, found nothing | 64 |
| `check_resources.py`, `check_hint_keys.py`, `test_service_worker.cjs`, `bash -n`, `git diff --check` | Passed | |

The release review added four browser unit tests for delayed hint replies, mismatched attempt IDs, newer recording formats and navigation during analysis.

`CoachSweepTest` plays all 861 puzzles and proves every pattern that is found.

| Cost | 1.9.0 | 1.8.0 |
|---|---|---|
| `web.js` | 1,058,115 bytes (295,248 gzipped) | 998,993 (277,592) |
| English app texts, fetched at the start | 131,527 bytes | 126,381 |

| Time for a review, headless Chromium, 14 solves | Median | Most |
|---|---|---|
| Until the board is drawn | 8 ms | 10 ms |
| Until the moments are found | 40 ms | 45 ms |
| The same with the processor slowed four times | 265 ms | 328 ms |

At full speed no task took longer than 50 ms. Slowed four times, the longest took 73 ms.

### Fixes during review

- A delayed hint reply now checks the saved board and attempt before adding anything to the timeline. This protects moves made in another tab and avoids recreating a finished recording.
- A recording has to match the puzzle, givens and attempt. If it does not, the review starts from the current board and labels the missing history.
- Finishing a solve preserves recordings written in a newer format.
- Moving back to the beginning before analysis finishes now keeps the board there when suggestions arrive.

### Touch controls

A tap on the icon of a button was ignored if another tap came less than 0.7 seconds before. This was also in 1.8 and affected every button with an icon. It showed when going through moves quickly.

### Emulated only, or not verified

- Everything ran in a headless Chromium-based browser on Linux. Phone sizes, touch, 200% text, forced colours and reduced motion were **emulated**.
- **No physical phone, no Firefox or Safari, and no screen reader** was used. Names, roles, focus and announcements were checked in the DOM only.
- Layout, overflow and contrast were checked by script in every theme at all six sizes. Contact sheets covered the four themes and each of the six sizes, but not every combination was looked at.
- The new texts were translated by AI and have not been reviewed by native speakers.
- The production nginx and Docker setup was not run.

## Known limitations

- Most moments in easy puzzles are about singles, because there is usually one available.
- The question for a subset, fish or wing names the technique. Only the cells are left to find.
- Harder techniques that hints can use, such as chains, are not suggested in a review.
- Reviews do not move between devices, cannot be imported, and are deleted with the site's data.
- A review shows no times, so it cannot say where a player spent them.

## Release checklist

- [x] Version is 1.9.0 in `AppUtils.kt`, `index.html`, `service-worker.js` and the changelog
- [x] Automated tests, production build and browser scenarios pass
- [x] Upgrade from 1.8.0, rollback and a second upgrade tested
- [x] Review the changes and run regression tests
- [ ] Try a review on a real iPhone and Android phone
- [ ] Try a review with VoiceOver or TalkBack, and NVDA
- [ ] Have native speakers look over the new texts
- [ ] Deploy to production
