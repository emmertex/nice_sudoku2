# Nice Sudoku 1.5.0: Mobile Layout, Controls, Onboarding and Accessibility

Release for 2026-12-24. Production deployment is a separate step.

## What changed

| Area | Behaviour in 1.5.0 |
|---|---|
| Phone layout | The board fills the width, with the controls directly below. The page scrolls if the parts really do not fit; nothing is cropped |
| Phone on its side | Board on the left, controls and hints on the right. 1.4.1 cropped the board here |
| Controls | Icon and label for Place, Notes, Multi, Undo, Erase and Hint. A line says what the next tap will do |
| Locked digits | Lock icon on the key, and a Release button. Multi-select offers "Remove selected" and "Remove others" |
| Hints | Sidebar or card depending on the room there is, following the Auto, Sidebar and Below setting. A sidebar that would leave no usable board becomes a card |
| Play styles | Relaxed, Classic and Training on the first visit, with Skip. Also in Settings. Each shows what it will change first |
| Accessibility | One Tab stop for the board, arrow keys, named cells, spoken changes, focus that survives redraws and returns after dialogs, paused values hidden, reduced motion, forced colours |
| About | Holds the version number and the changelog link |

## Measured board size (CSS px, hints closed, then open)

| Window | 1.4.1 | 1.5.0 | 1.4.1 with hints | 1.5.0 with hints |
|---|---|---|---|---|
| 390×844 | 334 | **370** | 304 | 325 |
| 320×568 | 264 | **300** | 180×168, cropped | 240 |
| 844×390 | 180×151, cropped | **374** | – | 374 |
| 768×1024 | 709 | 748 | 414 | 482 |
| 1366×768 | 479 | 516 | 479 | 516 |
| 1920×1080 | 760 | 806 | – | 806 |

At 390×844, toolbar buttons went from 26 to 54 px high and number keys from 34.5 to 55.7 px. Every toolbar button and number key is at least 44 px high at all tested sizes. On narrow phones the keys are narrower than that (37.5 px at 390, 29.8 px at 320), because nine stay in one row.

Before and after: [390×844](docs/release-1.5.0/phone-390x844.png), [320×568](docs/release-1.5.0/phone-320x568.png), [844×390](docs/release-1.5.0/landscape-844x390.png), [1366×768](docs/release-1.5.0/desktop-1366x768.png). Also: [themes and dialogs](docs/release-1.5.0/themes-and-dialogs.png).

## Decisions worth knowing

- `GameLayout.kt` alone decides sizes and placement. The CSS and the hint diagrams use the same proportions, so they cannot drift apart.
- A play style changes only candidate mode, mistake detection, clock, pencil mark display, highlighting, number entry and hint detail. Theme, hint placement and time tracking are never touched.
- Relaxed hides the clock but still records time. The text says so, and says how to stop recording.
- Relaxed shows pencil marks only in a notes mode or with hints open. This is the new "When needed" setting.
- Changing to or from Manual pencil marks resets the marks on the open puzzle, so it asks first when there is something to lose. Cancel changes nothing.
- In Manual mode the Hint button explains why hints are off and offers to switch.
- On the first visit, no puzzle is loaded and no clock runs until a choice is made. Anyone with a save or a stored preference is treated as a returning player.
- "Powered by StormDoku" moved out of the game header to make room. The credit remains in About.

The final review added protection for notes saved by another tab during a style change. Opening a shared puzzle while the welcome dialog is visible now ends onboarding. Pausing hides the hint panel and resuming restores it.

## Compatibility

- Saved games are unchanged. Four preferences were added (`nice_sudoku_preset`, `_show_timer`, `_marks_display`, `_guided_hints`). Without them the game behaves as in 1.4.1.
- Tested with a real 1.4.1 production build: board, notes, undo history, mistakes and preferences survived the upgrade, no onboarding appeared, the old cache was replaced, offline play and undo of a 1.4.1 move worked, and 1.4.1 could read the save after a rollback.
- No backend change and no new dependency. Icons are inline SVG, so there are no new files to cache.

## Verification (2026-12-24)

| Check | Result | 1.4.1 |
|---|---|---|
| `:backend:test` | 80 passed | 80 |
| `:shared:jvmTest` | 7 passed | 7 |
| `:shared:jsBrowserTest` | 10 passed | 10 |
| `:web:jsBrowserTest` | 74 passed | 60 |
| Total | **171 passed** | 157 |
| `scripts/test_browser_workflows.mjs`, with a local backend | **29 of 29** | 18 |
| `scripts/check_resources.py` | 861 puzzles and release references passed | 861 |
| `scripts/check_hint_keys.py` | 0 errors, 16 warnings | 16 |
| `scripts/test_service_worker.cjs`, `bash -n`, `git diff --check` | Passed | |

The new browser scenarios cover the first visit, Skip, previewing and applying styles, cancelling, shared links, returning players, keyboard focus, accessible names, the paused accessibility tree, mode switching, swipes, board size and control bounds, rotation, windows equal to 200% zoom, hint placement, diagram alignment (within 1.2 px, also at 150% text size and after rotation) and all 11 languages at 320 px.

Screenshots at the six sizes in all four themes were taken and a selection inspected. A one-off contrast check found no visible text below WCAG AA in the game, multi-select, hint, settings, play style and puzzle browser screens; it does not account for gradients.

Testing also found that a redraw when the backend check finished could swallow a click in progress. That redraw no longer happens.

### Emulated only, or not verified

- All of the above ran in headless Brave on Linux. Touch, phone sizes, rotation and 200% zoom were **emulated**.
- **No physical phone, no Firefox or Safari, and no screen reader** was used. Names, roles and announcements were checked in the DOM and the browser's accessibility tree.
- Safe areas (notches) are handled in the code but could not be tested.
- The new translations were written by AI and have not been reviewed by native speakers.
- The production nginx and Docker setup was not run.

## Known limitations

- With hints open at 320×568, the hint card extends slightly below the window and the page scrolls.
- Technique names and some older hint and import messages are still English in every language.
- The ePaper theme still describes candidates by colour ("green", "yellow") in some hint texts, as before.
- The backend allows 60 API requests a minute per client. Beyond that, the hint panel says there are no hints rather than that the limit was reached.

## Release checklist

- [x] Version is 1.5.0 in `AppUtils.kt`, `index.html`, `service-worker.js` and the changelog
- [x] Automated tests, production build and browser scenarios pass
- [x] Upgrade from 1.4.1 and rollback tested
- [x] Review the diff and commit
- [ ] Try it on a real iPhone and Android phone: entry, rotation, notch, browser bars
- [ ] Try the board with VoiceOver or TalkBack, and NVDA
- [ ] Have native speakers look over the new texts
- [x] Confirm the changelog date
- [ ] Deploy to production
