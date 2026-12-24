# Nice Sudoku 1.6.0: Daily Puzzles, Personal Statistics and Progress

Release for 2026-12-24. Production deployment is a separate step.

## What changed

| Area | Behaviour in 1.6.0 |
|---|---|
| Daily Sudoku | One puzzle for each date, the same for everyone. A Today card in the menu and the puzzle browser offers Play, Continue or Review |
| Calendar | Past dates can be played as practice, future ones are closed. Completed, in progress and not played differ by icon and wording as well as colour |
| Streak | Off unless switched on in the calendar. No reminders or warnings |
| Progress | Completed puzzles, best and average times, hint requests, recorded mistakes and recent results. Daily, library and custom puzzles are kept apart |
| Personal bests | One line in the completion dialog when a comparable time was beaten |
| Library | Solved and available puzzles for each difficulty, with one button to continue or start one |
| Bookmarks | In the game header, the puzzle details and the puzzle browser, with a Bookmarked filter |
| Shortcuts | **T** for the daily puzzles, **S** for progress |

Screenshots: [daily puzzles](docs/release-1.6.0/daily.png), [progress](docs/release-1.6.0/progress.png), [completion at 320 px](docs/release-1.6.0/completion-320.png), [phone on its side, desktop](docs/release-1.6.0/wide.png).

Testing also uncovered an older fault: **played offline, 1.5.0 showed internal names such as `[ui.gameScreen.title]` in place of every text.** Language files were read in a way that bypasses the offline cache. This is fixed, including switching language offline.

## What the figures mean

| Figure | Definition |
|---|---|
| Completion | One finished attempt. Undoing and solving again, or reopening a finished puzzle, adds nothing. A confirmed restart begins a new attempt |
| Puzzles solved | Different boards among the completions |
| Best and average time | Only times that cover the whole puzzle. Left out: play without time tracking, zero times, and imports that were already under way. The number of times is always shown |
| Hint requests | How often hints were asked for, not how many were followed |
| Recorded mistakes | Counted only while mistake detection is on. "Checked in 3 of 5" says for how many completions that was so throughout |
| Personal best | Strictly faster than every earlier comparable time: same kind of puzzle and same difficulty. Replays and solves with hints count. Ungraded custom puzzles are compared only with themselves |
| Library progress | Bundled puzzles with a library result or a finished save, out of the whole catalogue. Daily games do not count, even on the same board |

A board that was imported already solved is never a result. With the clock hidden, times are still recorded, but the completion dialog shows neither the time nor a personal best.

## Date rules

- The schedule starts on Monday 2026-11-30. It depends on the date alone, so it needs no server.
- Monday Beginner, Tuesday Easy, Wednesday Medium, Thursday Tough, Friday Hard, Saturday Expert, Sunday alternately Diabolical and Tough. No board returns within 420 days.
- "Today" is the date on the player's device. The card changes at midnight; an open puzzle is not even redrawn and keeps its own date.
- A day counts towards the streak if its puzzle was solved on that same local date. Later solves are marked as completed, without credit. A streak that ends yesterday is current until today is over.
- Published dates must keep their puzzles. Fixed test dates and a digest of the boards guard this; see [DEVELOPMENT.md](DEVELOPMENT.md).

## Storage, upgrade and rollback

- Everything stays in the browser. There is no account, tracking, new dependency or backend change.
- Each daily game, result and bookmark has a storage key of its own. A move rewrites no history, and tabs cannot overwrite each other's results. Version 1.5 does not see these keys.
- Games finished before 1.6 are taken over once, without a date. They never count towards a streak and are not listed under recent results.
- Clearing statistics keeps games, preferences and bookmarks, and older games are not taken over again. Library progress still counts finished games that are saved.
- The recovery export contains all of the new data.
- **Rollback to 1.5.0 was tested with its real build.** Its games, notes and preferences work. Daily games and results stay stored, unseen, and are back after the next upgrade.

## Verification (2026-12-24)

| Check | 1.6.0 | 1.5.0 |
|---|---|---|
| `:backend:test` | 80 passed | 80 |
| `:shared:jvmTest` | 23 passed | 7 |
| `:shared:jsBrowserTest` | 26 passed | 10 |
| `:web:jsBrowserTest` | 108 passed | 74 |
| Total | **237 passed**, none failed or skipped | 171 |
| `scripts/test_browser_workflows.mjs`, with a local backend and the 1.5.0 build | **39 of 39** | 29 |
| `scripts/check_resources.py` | 861 puzzles, schedule, translations and release references passed | 861 |
| `scripts/check_hint_keys.py` | 0 errors, 16 warnings | 16 |
| `scripts/test_service_worker.cjs`, `bash -n`, `git diff --check` | Passed | |

The release verification ran with a temporary Java 17 JDK. Three additional browser unit tests reproduced issues before the fixes and passed afterwards. Restarting an already solved import no longer earns a result. Malformed entries with missing identities are excluded from statistics and flagged. Clearing statistics preserves results recorded by another tab after the reset.

The new browser scenarios cover the daily game beside its library twin, midnight, five time zones including clock changes and a leap day, a daily game resumed offline, calendar practice, bookmarks, personal bests, clearing, and the upgrade from 1.5.0. They also check the new screens in all 11 languages at 320 px, in all themes at six sizes, at window sizes equal to 200% zoom, and with Tab, arrows and Enter only. Text contrast on the daily and progress screens is at least 4.5:1 in every theme; the check does not account for gradients.

One 1.5 test selected a menu button by position. It now uses its key, because the Progress entry moved it.

### Emulated only, or not verified

- Everything ran in headless Brave on Linux. Phone sizes, touch, time zones and zoom were **emulated**.
- **No physical phone, no Firefox or Safari, and no screen reader** was used. Names, roles and states were checked in the DOM only.
- The new texts were translated by AI and have not been reviewed by native speakers.
- Reduced motion and forced colours have styles but were not looked at on the new screens.
- The production nginx and Docker setup was not run.

## Known limitations

- Results do not move between devices or browsers, and clearing the site's data deletes them.
- A game finished in 1.5.0 after a rollback counts towards library progress, but not in the statistics.
- Someone who changes the device's clock can earn streak days. Nothing depends on it.
- Each daily game takes about 2,500 characters or more of storage, and none are removed automatically. At one a day that is about 1 million characters a year, of roughly 5 million that browsers allow a site. If storage is full the app says so and offers a recovery copy.
- The daily pool uses the same puzzles as the library, so a player may meet a board twice.
- On small phones held sideways the bookmark button is left out of the game header; it is in the puzzle browser.

## Release checklist

- [x] Version is 1.6.0 in `AppUtils.kt`, `index.html`, `service-worker.js` and the changelog
- [x] Automated tests, production build and browser scenarios pass
- [x] Upgrade from 1.5.0 and rollback tested
- [x] Review the diff and commit
- [x] Preserve the published schedule from 2026-11-30 and confirm the changelog date
- [ ] Try the calendar and a daily puzzle on a real iPhone and Android phone
- [ ] Try the calendar and Progress with VoiceOver or TalkBack, and NVDA
- [ ] Have native speakers look over the new texts
- [ ] Deploy to production
