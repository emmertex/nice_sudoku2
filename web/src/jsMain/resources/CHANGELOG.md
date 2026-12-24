# v1.9.0 - 2026-12-25

### Improvements
- Choose Review this solve after a win to walk through your moves at your own pace
- Explore up to three moments from your game, such as a position where you asked for a hint. Start with a question and reveal the area, pattern, reasoning and move one step at a time
- Compare your next move with a verified suggestion. Labels distinguish the two even without colour
- Open a lesson or three practice questions, then return to the same moment. An unfinished practice session stays safe
- Find up to ten recent solves in Progress. Delete one or all without affecting games, results or statistics
- Recording is on by default. Turn it off in Settings to remove unfinished recordings. Moves stay in this browser without individual timestamps. Recovery backups include recordings. Shared links and puzzle exports exclude them
- Review works offline in all 11 languages. With the board focused, use Page Up and Page Down to step through moves
- Fixed missed taps on button icons during rapid navigation


# v1.8.0 - 2026-12-25

### Improvements
- Six new interactive lessons: Hidden Triple, Naked Quadruple, Hidden Quadruple, Swordfish, Skyscraper and Two-String Kite. The lessons on triples and fish also say how to tell similar techniques apart
- 56 new practice positions. Every one of the 16 courses now has six
- Practice sessions of three, five or ten questions. Take the recommendation, or choose a family or single techniques. Each question says why it was chosen
- Recognise the technique first: a session can hide the name of the technique and ask you which one applies before you look for the move
- Exercises come back for review after 1, 3, 7 and 14 days, or the next day if you needed help. Nothing expires, and there is no countdown
- My practice shows for each technique what you have tried, solved on your own and could review, and when you last practised
- Leave a session at any time and resume it later, also offline. Your games and statistics are never touched
- Older tabs now check for a newer practice session before starting or discarding one. Loading release notes no longer interrupts the first style choice


# v1.7.0 - 2026-12-24

### Improvements
- New Learn screen: a searchable guide to 35 solving techniques, with a short introduction to rows, columns, boxes and pencil marks. Find it in the menu, in Help, in a hint, or press L
- Interactive lessons for ten techniques, from Naked Single to XYZ-Wing. Each shows on a real board what to look for, why it works, a common mistake and the exact move
- Four practice positions for each of them. Choose your answer, submit it, and get specific feedback. Show why and Reveal help when you are stuck, and Mixed review combines the techniques you know
- Your game waits while you learn: the board, notes, undo steps and clock are just as you left them. Practice never changes your statistics or streaks
- New setting for step-by-step hints: first where to look, then the technique, the pattern and the move. Apply makes the move for you, and one Undo takes it back
- Hints say why none arrived, such as no connection or too many requests, with a button to try again
- Lessons and practice work offline once the game has loaded, in all 11 languages


# v1.6.0 - 2026-12-24

### Improvements
- Daily Sudoku: a new puzzle every day, the same for everyone. Find it in the menu and the puzzle browser. It never interrupts a game, and works offline once the game has loaded
- A calendar of past daily puzzles, to continue, review or practise. If you like, it can also show your daily streak
- New Progress screen with your completed puzzles, best and average times, hints and mistakes, for daily, library and custom puzzles separately. Puzzles you finished in earlier versions are included
- The completion dialog tells you when you beat your best time for a difficulty. It stays quiet if you have hidden the clock
- See how much of each difficulty in the library you have solved, and continue or start a puzzle from there
- Bookmark any puzzle, and list your bookmarks in the puzzle browser
- Restarting a puzzle keeps the results you have already earned
- Results and bookmarks stay in your browser. You can clear the statistics without losing games
- New keyboard shortcuts: T for the daily puzzles, S for your progress

### Fixes
- Fixed buttons and menus showing internal text names instead of words when playing offline


# v1.5.0 - 2026-12-24

### Improvements
- A larger board on phones, with the controls right below it. On a phone held sideways, the controls move beside the board
- New toolbar with icons and labels for Place, Notes, Multi, Undo, Erase and Hint, and a line that says what your next tap will do
- A locked number shows a lock, and one tap releases it. Multi-select notes shows whether a tap removes the selected notes or all others
- New play styles: Relaxed, Classic and Training. Choose one when you first play, skip, or find them later in Settings
- New settings to hide the clock, show pencil marks only when needed, and open hints as a guided explanation
- Hints explain why they are off when you write your own pencil marks, and offer to switch
- Keyboard navigation across the board, with named cells and screen reader announcements in all 11 languages
- Clearer 3×3 boundaries, stronger contrast in all four themes, and markings that do not rely on colour alone
- The version number and changelog are now in About

### Fixes
- Fixed the board being cut off on phones held sideways, and on small phones with hints open
- Fixed keyboard focus being lost after moves and when closing dialogs
- Fixed the numbers of a paused game remaining readable to screen readers
- Pausing hides open hints until you resume
- Switching play styles protects pencil marks saved in another tab
- Fixed hint diagrams drifting from the pencil marks when the window or text size changes
- Animations respect the reduced motion setting of your device


# v1.4.1 - 2026-12-24

### Improvements
- More predictable number entry and selection. A number entered in a selected cell is now released afterwards; to keep it, choose "Keep number selected" in Settings
- The game asks before deleting a save or custom puzzle, or restarting a puzzle with progress
- Next Game offers choices when a category has no new puzzles
- Clearer explanations for advanced wing techniques

### Fixes
- Fixed selected numbers carrying over into new puzzles
- Fixed an issue that could overwrite existing puzzle progress
- Protected newer progress when another tab saves while a restart or delete dialog is open
- Fixed the pause overlay briefly sliding sideways
- Fixed completion times continuing to increase after solving a puzzle
- Fixed incorrect highlighting in certain advanced hints
- Fixed mistakes being counted in imported puzzles with more than one solution
- Fixed scrolling on touchscreens sometimes pressing the button under your finger
- Improved consistency when switching between puzzles


# v1.4.0 - 2026-10-11

### Improvements
- Faster, more reliable hints and grading when many people are playing at once
- Very hard puzzles now time out cleanly instead of tying up the server
- Puzzle solutions are now worked out on your device, with no server round-trip
- Starting a new hint request cancels any earlier one still in progress

### Fixes
- Temporary server errors are no longer remembered and repeated for the same puzzle


# v1.3.2 - 2026-09-28

### Improvements
- Big improvements to Hint Clarity and Completeness
- Improvements to Translations (AI Qwen3.8)


# v1.3.1 - 2026-09-09

### Fixes
- Corrected build errors, hint application validation, and stale background responses.
- Preserved play time across pauses and restored notes correctly when undoing moves.
- Improved release updates, request limits, and keyboard handling in dialogs.

### Improvements
- A new Sudoku icon, with matching browser, home-screen, and maskable artwork.
- Release cards with readable dates, nested lists, links, and expandable history.

# v1.3.0 - 2026-09-09

### Bug Fixes
- Grid validation now correctly detects duplicate values in rows, columns, and boxes
- Backend no longer overwrites newer local game state from stale responses
- Late solution and grading callbacks no longer update the wrong saved puzzle
- Candidate eliminations no longer leak into the automatic candidate layer
- Elapsed time now persists correctly across pause/resume cycles
- Keyboard input no longer bypasses pause state or modal overlays
- Manual note additions now appear in undo history
- Persistent cached hint IDs now remain usable after restart or eviction
- Technique matches are now validated against the submitted board state
- Backend body limits now enforce size during streaming reads
- Proxied deployments no longer rate-limit all users as one client
- Localized strings now decode JSON escape sequences correctly
- Changelog and puzzle library now load correctly on language-prefixed routes

### Delivery Improvements
- Production bundle now requires revalidation on each visit
- Development server now proxies API requests to backend
- Local production server uses nginx matching deployment configuration

### New Features
- Added favicon and PWA app icons
- Service worker registration for offline support and PWA functionality

# v1.2.0 - 2026-08-25

### Features and Bugs
- Overhaul of the hint system
  - Add missing hints
  - Fixed some broken hints
  - Enhanced the hint display
  - Regression tests
  - This is the biggest update since implementing hints.


# v1.1.0 - 2026-08-16

### Features
- **Hint Placement Setting** -- choose where the hint panel appears, instead of it being automatic only
  - **Auto** (default): original behavior, sidebar when there's room and a card below otherwise
  - **Side**: always show hints in a right-hand sidebar beside the board
  - **Below**: always show hints in a card below the board
  

# v1.0.0 - 2026-06-21

### This shall be v1 - A nice sudoku app.
- Weeks of no complaints or issues
- Now fully running in docker, so, so can you
  - Just clone the repo, and run `docker compose up` to run locally
  - Be warned, solving complex puzzles needs a lot, several GB of RAM, and a lot of CPU
  - That is why I host the solver, and cache it.  So the cache will grow too!
  - Don't think it tiny, this project is heavy!

### Announcing Carbon - A nice todo app.
- https://carbon.etx.sx
- The right blend of Todo and GTD
- Todo apps were always too simple
- GTD apps were too busy and complex
- All were too expensive
- Carbon is a free, fully offline app in your browser
- BUT
- Run your own sync server and it is so much more
  - Just configure your .env and run with docker
  - Share and collaborate with family, friends, colleagues
  - Link to your LLM to have it help in comments
  - OR link AI Agent, have it perform real world tasks and manage assigned tasks.
  - Designed to work with Home Assistant and Hermes/OpenClaw.
  - SKILLS.md, websocket server, and systemd service included for your Agent.


# v0.10.3 - 2026-06-05

### Bug Fix
- That damn pause overlay -- again. 

### Features
- More puzzles
  - From 25 to 200 puzzles on Beginner, Easy and Medium
  - from 25 to 100 puzzles on Tough
  - from 25 to 64 on Hard 
  - from 25 to 67 on Expert
  - from 24 to 30 on Diabolical
  - All Original



# v0.10.2 - 2026-05-21

### Bug Fix
- **Hints not valid, as pencil notes were already removed. - Very rare.**
  - Potentially the Grid changed after the fetch
  - Potentially out of order async response
  - So the hint will be re-validated at display time
  - If the hint is invalid, it will be refetched, and the display updated.
  - This may cause the wrong hint to be displayed for a short period of time.

# v0.10.1 - 2026-05-19

### Features

**In order to help avoid being in the wrong mode and not noticing, the action that will be performed is shown in each of the cells. **
- In Placement mode, the candidate number selected in the number bar is bolded.
- In Pencil/Note mode, there will be a slash through the numbers being removed
- In multiselect mode, the same, all numbers removed will have a slash through them
- The lightened background in Pencil mode no longer happens, the indication is the numbers only.

### Fixes

- When on mobile devices, and opening hints, the UI became too small, with much too large margain on the right and bottom.
- Notes favored vertical orientation too much.
- Lots of cleanup of UI inconsistancies, updates of hints, and alike.
- Removal of dead code.


# v0.10.0 - 2026-05-18

### Features
**Multi Select Mode**
- REMOVED second selection bar in "Advanced Mode"
- "Advanced Mode" now Multi Select Notes
- Multi Select Notes is now Action -> Cell order, as it is with Place and Notes modes
- Multi Select Mode has 2 sub-modes, clear all selected notes, or clear all but selected notes

### Fixes
- Pause Screen was blocking menu on some web browsers, this should no longer happen.


# v0.9.2 - 2026-04-03

### Fixes
- Fixed the Zoom/Flash glitch when selecting numbers in the number bar, when the Y axis is the zoom constraint. (render was before DOM, now after).
- Entire grid gets slight colour change when in "Notes", to save accidential errors by forgetting which mode it is in.


# v0.9.1 - 2026-04-02

### Fixes
- Hints now display correct text in vertical mode.
- Further improvements to pencil marks on small viewports
- Pause Menu let's user know it can be disabled in settings
- Moved Puzzle Name from Title Suffix to it's own Subtitle


# v0.9.0 - 2026-04-02

### Features
- Viewing, Changing, Importing and Exporting Puzzle Metadata
- Export of more formats.
- - Origional Puzzle
- - * 81 Char String, the standard format shared online in most places
- - * Complete Format.  Compatible with Sudoku Coach, but with additional metadata.
- - ** Givens
- - ** Pencil Marks
- - ** Origional Puzzle
- - ** Puzzle Title
- - ** Puzzle Author
- - ** Puzzle Author Contact Info
- - ** Puzzle Description
- - Current State
- - * 729 Char String, Pencil Marks Only. This is commonly used in apps like HoDoKu.
- - * 891 Char String, Current Puzzle State, Pencil Marks, And Origional Puzzle.  Intended to resolve limitations of HoDoKu format.
- - * Complete, Compatible with Sudoku Coach, but with additional metadata.
- - ** Everything mentioned for Origional Puzzle, but additionally.
- - ** Play Time
- - ** Mistake Count
- - ** Hints Used Count 
- Puzzle Max Size increased 1.5x
- Display Puzzle Title on main screen.
- Title to show Puzzle Info.
- New Setting.  Track Play Time.
- - When enabled, any movement from the play screen will pause the timer, and block the play screen.
- - When this is disabled, the "Pause" screen will not show up, and play time will always stay as 0.
- - Puzzle Time will not start counting unless a new puzzle ist started AND this setting is enabled

# v0.8.3 - 2026-04-01

### Fixes
- Resolved issue of pencil marks appearing outside the cells boundaries.

# v0.8.2 - 2025-12-30

### Features
- Help Button
- - Because of buttons without text, this opens a modal that explains all icons
- - Did not use tooltips, as using with touchscreen on notebooks was causing stuck tooltips
- - A link to the Main Help modal is also in the Help Button modal, explaining how the game works, keybaord shortcuts, and alike

### Fixes
- CORS


# v0.8.1 - 2025-12-18

### Features
- Language now supports Hints! 
- - Kind of - It is still WIP, but but the language files are in place, and most parsers.
- - Main pupose is to be able to start working on language files.


# v0.8.0 - 2025-12-17

### Features
- Improvements to hints
- - Almost all that are unfinished, should now be useful
- More code cleanup
- - Hopefully no more crashing backend

### Todo
- Continue working on hints
- Language Support for Hints
- Move solver Offline
- Scale better for weird aspect ratios
- - Galaxy Flip when closed, too small
- - Galazy Fold and Pixel Fold when open, too small

# v0.7.1 - 2025-12-12

### Features
- Support Multiple Languages ( Machine Translated )
- - ar, bn, de, en, es, fr, hi, pt, ru, ur, zh

### Bugfix
- International English and Simplified English mismatch causing issues.
- - All codebase refactored to use International English, for consistency.

# v0.6.1 - 2025-12-10

### Features
- Backend caches responses and processing, for much faster response times, and reduce server load and memory usage.
- ePaper Theme Tweaks - still needs much more work
- Code Cleanup


# v0.6.0 - 2025-12-10

### Anouncement
This release is special, because...
- Feature Parity (of features I want to keep), and in some areas, in front of my previous Sudoku Game written in Godot
- - Except solving algorithms, as they are external for now
- All puzzles playable, with no known issues of actual gameplay

Roadmap for now includes these milestones, intended to be, but not necessarily this order
- Increase Test Coverage
- Fix Theming and UI Issues
- Hint Caching
- Implement detailed explanations for all hint types
- Android App
- Native Local Solvers (100% Offline)

### Features
- **Support for Sudoku Coach Format**
- - Thank you Jan!  https://sudoku.coach
- - Importing of SCv7_32 format
- - Exporting of SCv7_32 format
- **Sudoku Coach Optional Extended Meta Data**: Ignored by sudoku.coach, but shareable between Nice Sudoku
- - Puzzle: Title
- - Puzzle: Author
- - Puzzle: Author Contact
- - Puzzle: Description
- - Player: Play Time
- - Player: Mistakes Made
- - Player: Hints Used
- **New Game Mode**
- - **Cell First**: Traditional cell first experience.
- - **Fast Mode**: as previous, number first, click cell to place
- - **Advanced Mode**: as previous, Select multiple numbers first.
- **Hint Counter**
  - **Hint Counter**: Added a counter to track the number of hints used in the current puzzle
- **New Candidate Mode setting**:
- - **Auto Mode**: (default): Auto-calculate pencil marks, hints and error detection enabled
- - **Manual Mode**: Start with blank pencil marks, fill them yourself, hints and pencil mark error detection disabled
- - Switching modes resets current puzzle's pencil marks with confirmation dialogue
- **Highlight Modes** are now fully implemented.
- - **Pencil Mode**: Highlighting of cells with that numbers pencil mark present (Fast and Advanced Mode Only)
- - **Placed**: Highlighting of cells with that number, placed and given.
- - **RCB Selected**: Highlighting of the Row, Column, and Box of the selected cell. (Cell First Mode Only)
- - **RCB All**: Highlighting of every Row, Column and Box of every Cell with that number, placed and given.
- **Better Handling of Imported Puzzles**
- - Puzzles are graded on import, showing a difficulty
- - If Puzzles have attribution or other Metadata, it is retained and kept
- - Sharing of play game state, including puzzle state, pencil marks, and timer.
- - Custom Puzzles can now be deleted.

### Bug Fixes
- Loading a puzzle via URI will now clear the URL as to avoid unintentional re-importing of the same puzzle
- Difficulties show correctly in the Resume Game Browser
- Resume Game Browser now scrollable
- Removed the Welcome Message



# v0.5.2 - 2025-12-09

### Fixed Issues
- Loss of connection to the backend can now recover without reload of the page.
- Hint button how changes to indicate that it is waiting on the backend to solve.
- - It used to show nothing, and appear as a silent fail.
- Added more missing descriptions for techneques.
- - Missing description was causing valid solves to be incorrectly filtered.


# v0.5.1 - 2025-12-09

### Fixed Issues
- Fixed issue where imported puzzle had mismatched frontend and backend.

# v0.5.0 - 2025-12-09

### Features
- Support Sudoku Coach Format import/export
- - Givens, Puzzle State and Candidates
- - Colours are not supported, and are stripped if imported
- Timer Pausing, with Blur over Game Screen
- - Manual Pause next to timer
- - Pause on loss of window focus

# v0.4.4 - 2025-12-08

### Features
- Increased Candidate Font Size
- Revised themes
- - Prioritised readability over appearance
- - Dark Themes are Okay
- - Light Theme is still bad
- - ePaper Theme is now usable on ePaper, but bad.
- - If anyone is good at theming, comtact me!


# v0.4.3 - 2025-12-08

### Complete Code Cleanup and Organisation
- Frontend: All done!

# v0.4.2 - 2025-12-08

### Features
- Share games, both original and game state, with URL!
- Return the 81, 810 and 891 format game states for import and export
- Complete code reorganization


# v0.4.1 - 2025-12-08

### Complete Code Cleanup and Organisation
- Backend: Finished for now
- Frontned: Finished for now, but needs a LOT more!


# v0.4.0 - 2025-12-08

### Complete Code Cleanup and Organisation
- Backend: Mostly Done
- Frontned: Started


# v0.3.5 - 2025-12-07

### Fixed Issues
- Fixed edge case where 2-string kite would display a wrong chain link


# v0.3.4 - 2025-12-07

### Fixed Issues
- Hint Highlighting only worked in horizontal, now both.


# v0.3.3 - 2025-12-06

### Fixed Issues
- Hint Lines now under numbers and grid -- not great, but something

### Hint System
- Added X-Wing Explanation and Highlighting
- Added Two-String Kite Explanation and Highlighting


# v0.3.2 - 2025-12-06

### Fixed Issues
- Restored missing Next/Prev button on vertical hint view.
- Error on changelog loading on startup will no longer show
- Hint Priority sorting by backend, as during gameplay, simpler hints were not being shown.

# v0.3.1 - 2025-12-06

### Features
- Mistake Detection Settings
- - Off: Mistakes are not detected, and not counted
- - Placement: Mistakes are detected and counted when placing an invalid number
- - Candidate: Mistakes are detected and counted when removing a valid candidate
- Action/Undo Stack
- - Every action taken is stored
- - Undo walks back the action, not affected by natural candidates
- - Saved with the puzzle even after completion.


# v0.3.0 - 2025-12-06

### Features
- Hint System
- - Reordered technique difficulty
- - New user experience to minimise clicks/taps and scrolling
- Training Puzzles
- - Initial support for training Puzzles (not included)
- New puzzles, and puzzle format
- - Every puzzzle ranked
- - Puzzle generator based on qqwing
- - All source for generating and ranking puzzles included
- - New puzzle format, to include solution, elminating need to solve puzzle on load to detect mistakes
- - New difficulty rankings, to make it more logical and intuitive
- - Quality ratings, based on distribution and range of techniques needed.
- - Puzzle format can be expanded on as needed without breaking saves in the future.
- - **Lots** of difficulties, with information to see what techniques you need to know.

### Fixed Issues
- Fixed issue where Hint would remain on the wrong stage

### Known Issues
- Hint panel remains open, but does not load hints when loading a new puzzle
- Mistakes on Pencil/Candidate removal not detected

### Hint System Status
- Complete
- - Basic Techniques
- Features Implemented
- - Cell and Candidate Highlighting
- - Universal Interactive Descriptions
- - Vector Lines for Chains


# v0.2.4 - 2025-12-04

### Fixed Issues
- Rebuilt StormDoku to return all techniques.
- - Include StormDoku.jar in repo


# v0.2.3 - 2025-12-04

### Fixed Issues
- The Hint System for vertical layout now displays properly.
- UI Layout Improvements, much more vertically compact.


# v0.2.2 - 2025-12-03

### Features
- Hint System
- - Universal Interactive Descriptions
- - - Should work for **all** techniques, even before they are fully implemented
- - Naked Single, Double, Triple, Quadruple
- - - Including Pointing Eliminations
- - Hidden Single, Double, Triple, Quadruple
- - - Including Pointing Eliminations
- - Pointing Candidates


# v0.2.1 - 2025-12-03

### Minor Changes
- Bump versions
- Not moving ahead with Android for now, but got first build (unusable) working.


# v0.2.0 - 2025-12-03

### Features
- Hint system is now under development
- - UI now handles hint space required properly
- - - Landscape hint sidebar (right of game area)
- - - Portrait hint sidebar (bottom of game area)
- - Hints are validated before being shown
- - Highlighting of key cells and candidates started
- - Hints have "Explain button"
- - - Hints can have multiple steps
- - SVG Lines for ALS

### Known Issues
- Highlighting modes other than Pencil are erroneous.
- Returned hints are not logically chosen. 


# v0.1.2 - 2025-12-02

### Fixed Issues
- Returned hints are now valid
- - Takes into account the eliminated candidates

### Known Issues
- Hints are not really usable.
- - Highlighting does not show properly.
- - Highlighting modes other than Pencil are erroneous.
- - Returned hints are not logically chosen. 


# v0.1.1 - 2025-12-02

### Fixed Issues
- UI No longer exceeds viewport boundaries.

### Known Issues
- Hints are not really usable.
- - Highlighting does not show properly.
- - Highlighting modes other than Pencil are erroneous.
- - Returned hints are not logically chosen. 


# v0.1.0 - 2025-12-02

### Features
- Complete revamp on Advanced mode
- - Select any number of candidates per colour
- - Dedicated number bar per colour
- - Clicking badge in top right will switch between Fast and Advanced mode
- - All available (and only available) actions in a cell are available when selected.  This is based on the highlighting used.
- More Highlighting Types
- - If every candidate is satisfied, the cell will be hashed
- - Candidates highlighted in the colour used to highlight it

### Fixed Issues
- Switching between Fast and Advanced mode no longer causes stuck highlights.

### Known Issues
- Hints are not really usable.
- - Even if notes are eliminated, hints using them can be shown
- - Highlighting does not show properly.
- - Highlighting modes other than Pencil are erroneous.
- - Returned hints are not logically chosen. 
- UI occasionally exceeds viewport boundaries.
- - This is getting worse, now that Advanced needs more vertical space.


# v0.0.3 - 2025-12-01

### Features
- Themes
- - Blue, similar to dark original
- - Dark
- - Light, incomplete
- - EPaper, for e-ink devices, work in progress

### Fixed Issues

### Known Issues
- Hints are not really usable.
- - Even if notes are eliminated, hints using them can be shown
- - Highlighting does not show properly.
- - Highlighting modes other than Pencil are erroneous.
- - Returned hints are not logically chosen. 
- UI occasionally exceeds viewport boundaries.
- Leaving Advanced mode, if red is selected, it gets stuck on.
- In Menu, Two-Number Highlighting should only display when Advanced is selected.


# v0.0.2 - 2025-12-01

### Features  
- Changed the way notes are stored, to eliminate the bug where eliminations were being lost.  
- - **Breaking** Due to this new method of storing notes, existing games will not show any notes.  
- Added version information to the app. 

### Fixed Issues
- When finishing a game, clicked new game will start a game that has not been started.
- - The bug was, that if the next game had been started, it would restarted losing progress.
- Notes are occasionally lost.
- Colour choices in some places are bad
- - Red buttons in settings need to me changed to something better.
- - Black text in level selection page needs to be something better.
- Menu Back Button should be left top, not center justified.

### Known Issues
- Hints are not really usable.
- - Even if notes are eliminated, hints using them can be shown
- - Highlighting does not show properly.
- - Highlighting modes other than Pencil are erroneous.
- - Returned hints are not logically chosen. 
- UI occasionally exceeds viewport boundaries.
- Leaving Advanced mode, if red is selected, it gets stuck on.
- In Menu, Two-Number Highlighting should only display when Advanced is selected.


# v0.0.1 - 2025-11-30

### Features  
- Initial Preview Release  

### Known Issues
- Notes are occasionally lost.
- Hints are not really usable.
- - Even if notes are eliminated, hints using them can be shown
- - Highlighting does not show properly.
- - Highlighting modes other than Pencil are erroneous.
- - Returned hints are not logically chosen. 
- UI occasionally exceeds viewport boundaries.
- Leaving Advanced mode, if red is selected, it gets stuck on.
- Colour choices in some places are bad
- - Red buttons in settings need to me changed to something better.
- - Black text in level selection page needs to be something better.
- Menu Back Button should be left top, not center justified.
- In Menu, Two-Number Highlighting should only display when Advanced is selected.
