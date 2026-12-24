# Nice Sudoku 1.4.1: Gameplay Reliability and Bug Fixes

Maintenance release for 2026-12-24. The GitHub release and production deployment are separate steps.

## What changed

| Area | Behaviour in 1.4.1 | Root cause of the old behaviour |
|---|---|---|
| Changing puzzle | Selections, notes mode, hints, highlights, dialogs and pending hint requests are cleared on every path (new, resume, import, shared link, restart, delete, Next Game) | Each path loaded the board itself and none cleared the selected numbers |
| Number entry | Cell first: the number is entered, then released. Number first: it stays active until chosen again, Escape, or all nine are placed. Optional "Keep number selected" setting, off by default | A number entered in a selected cell stayed active and went into the next cell clicked |
| Saved games | Starting a puzzle that has a save continues it. Only a confirmed Restart resets it. Startup and Next Game choose puzzles without a save, or offer choices | `startNewGame` always wrote a new record, and startup picked at random from all puzzles |
| Several tabs | A stale tab opens the latest progress. A restart or deletion is cancelled if another tab plays while confirmation is open. Save timestamps stay ordered if the device clock moves back. | Saves never checked for a newer record |
| Completion | One transition stops the clock, saves the time and opens the dialog. Later saves change nothing | Completion was detected while drawing the screen, and later saves restarted the clock |
| Mistakes | Counted only against a solution proven to be the only one | Imports were compared with the first solution found, even if there were several |
| Wing hints | Roles come from the solver's typed chain data and are checked. If a pattern cannot be confirmed, the text is generic and nothing is marked | Roles were guessed by reflecting over field names, so display cells were presented as pattern cells |
| Touch | A swipe that starts on a button no longer presses it | Every `touchend` was treated as a tap |

Also fixed: switching candidate mode erased placed digits; turning time tracking off zeroed recorded times; deleting the active game let the next save recreate it; full-storage errors were not caught; messages were invisible in the puzzle browser.

### Decisions worth knowing

- Notes mode switches off when the puzzle changes, so a stray digit cannot remove a correct pencil mark. Multi-select mode and all settings are kept.
- Undoing or erasing on a finished puzzle reopens it. Its clock continues from the recorded time, without the time spent looking at the finished board.
- If moves were made with time tracking off, the completion time reads "Not tracked".
- The hint cache moves to `cache-v4.db`, because the server would otherwise replay the old wing explanations.

## Compatibility

- Storage keys and formats are unchanged. One optional field was added to saved games (`timeUntracked`) and one preference (`nice_sudoku_keep_number_selected`). There is no migration.
- Tested with a real 1.4.0 production build: board, notes, undo history and theme survived the upgrade, offline play worked afterwards, and 1.4.0 could read the 1.4.1 save after a rollback.

## Verification (2026-12-24)

| Check | Result |
|---|---|
| `:backend:test` | 80 passed (before: 64, of which 2 failed) |
| `:shared:jvmTest` | 7 passed |
| `:shared:jsBrowserTest` | 10 passed |
| `:web:jsBrowserTest` | 60 passed |
| `:web:jsBrowserProductionWebpack` | Built; `web.js` 754 KiB, webpack size warning (739 KiB before) |
| `scripts/check_hint_keys.py` | 0 errors, 16 warnings (19 before) |
| `scripts/check_resources.py` | 861 puzzles and release references passed |
| `scripts/test_service_worker.cjs`, `bash -n`, `git diff --check` | Passed |
| `scripts/test_browser_workflows.mjs` | 18 of 18 passed with a local backend |

The original wing regression tests in `HintQualityRegressionTest.kt` pass unchanged. Additional tests cover deletion, stale restart confirmations and clock changes.

The browser script runs the production build in headless Brave 159 with throwaway profiles. It covers number entry, notes, undo and erase, pause, switching and refreshing, completion, Next Game, reset and cancel, import, hints, touch, offline play, and all four themes at 320×568, 390×844, 768×1024, 1366×768 and 1920×1080. Wing explanations were opened in all 11 languages.

The web suite now gets the real language files (`web/karma.config.d/languages.js`). Without them its log passed 1 MB, and the Kotlin Gradle plugin dropped every result while still reporting success.

### Not verified

- Firefox, Safari and physical phones. Touch was emulated in Brave only.
- Screen readers. Roles, labels and focus were checked in code and tests only.
- New translations have not been reviewed by native speakers.
- The production nginx and Docker setup. nginx is not installed here, so a small test server stood in for it.

## Known limitations

- Some wings the solver reports include the cell being changed. These get a generic explanation with nothing marked.
- If a pencil mark has already been crossed out, an XYZ-Wing hint can name a hinge with only two marks left. The text allows for this.
- Strong-Wing (Windmill) hints, technique names and their one-line descriptions, and some import messages are still English in every language. Each non-English file still lacks 58 keys (62 before).
- When an outdated tab catches up with a newer save, the move that triggered it is dropped.
- A tab still open on 1.4.0 during the deploy shows raw key names in some wing hints until it is reloaded.

## Release checklist

- [x] Version is 1.4.1 in `AppUtils.kt`, `index.html`, `service-worker.js` and the changelog
- [x] Automated tests, production build and browser scenarios pass
- [x] Upgrade from 1.4.0 and rollback tested
- [x] Review the diff and commit
- [ ] Try it on a real iPhone and Android phone (entry, scrolling the puzzle browser)
- [x] Confirm the changelog date
- [ ] Deploy backend and frontend together, because the new hint texts need the new language files
- [ ] Expect slower first hints while `cache-v4.db` fills. Delete the old cache once a rollback is no longer needed
- [ ] Tell players to reload tabs that were open during the update


## Changelog

### v1.4.1 - 2026-12-24

#### Improvements
- More predictable number entry and selection. A number entered in a selected cell is now released afterwards; to keep it, choose "Keep number selected" in Settings
- The game asks before deleting a save or custom puzzle, or restarting a puzzle with progress
- Next Game offers choices when a category has no new puzzles
- Clearer explanations for advanced wing techniques

#### Fixes
- Fixed selected numbers carrying over into new puzzles
- Fixed an issue that could overwrite existing puzzle progress
- Protected newer progress when another tab saves while a restart or delete dialog is open
- Fixed the pause overlay briefly sliding sideways
- Fixed completion times continuing to increase after solving a puzzle
- Fixed incorrect highlighting in certain advanced hints
- Fixed mistakes being counted in imported puzzles with more than one solution
- Fixed scrolling on touchscreens sometimes pressing the button under your finger
- Improved consistency when switching between puzzles
