# Keyboard Shortcuts

This document describes all keyboard shortcuts available in Nice Sudoku. The shortcuts follow conventions similar to HoDoKu, making the game fully playable from the keyboard.

## Navigation

### Moving around the page
- **Tab** / **Shift + Tab**: Move between the board, the controls and the hints. The board is a single stop; use the arrow keys inside it
- **Enter**: On a cell, the same as clicking it: select it, or enter the locked number there. On a button, press it
- When a dialog closes, focus returns to the control that opened it. Dialogs that delete or replace something start on Cancel

### Cell Selection
- **Arrow Keys (↑ ← ↓ →)**: Move the cursor between cells
- **Ctrl + Arrow Keys**: Jump to the next unsolved cell in that direction
- **Home**: Move to the first column of the current row
- **End**: Move to the last column of the current row
- **Ctrl + Home**: Move to the top-left cell (cell 0)
- **Ctrl + End**: Move to the bottom-right cell (cell 80)

## Number Entry

### Place Mode
- **1-9** with an empty cell selected: Enter the number in that cell (or toggle a pencil mark when Notes mode is on). The number is then released, so the next cell you choose is only selected
- **1-9** otherwise: Lock the number on the number bar, or release it if it is already locked. Each empty cell you then click receives it
- To keep a number selected after entering it in a cell, choose **Settings → Number Entry → Keep number selected**

### Candidate Entry (Pencil Marks)
- **Ctrl + 1-9**: Toggle pencil mark candidate in the selected cell
- **Space**: If a number is selected (filter), toggle its candidate in the selected cell
- **N**: Toggle notes/pencil mode on/off (switches out of Multi-Select Notes if needed)

## Editing

- **Delete** or **Backspace**: Clear the selected cell (placed value or all pencil marks; cannot clear given cells)
- **Ctrl + Z** / **Cmd + Z**: Undo the last action
- **Escape**: Clear all selections (selected numbers and cell)

## Filters and Highlighting

- **F1-F9**: Set/change the filtered (selected) digit for highlighting

## Game Actions

### Hint System
- **H**: Toggle hint panel (show/hide available solving techniques)
  - Requires backend connection and Auto candidate mode. In Manual mode the Hint button explains this and offers to switch
  - When hints are visible and focus is not on the board (on the board, the arrow keys keep moving between cells):
    - **Arrow Up/Down**: Navigate through available hints
    - **Page Up**: Jump to first hint
    - **Page Down**: Jump to last hint
  - With step-by-step hints (Settings), Tab reaches **Tell me more**, **Step back** and, after the last step, **Apply**

### Pause
- **P**: Pause or resume

## Screen Navigation

- **M**: Open Menu/Settings screen
- **B**: Open Puzzle Browser screen
- **I**: Open Import/Export screen
- **T**: Open the daily puzzles
- **S**: Open your progress and statistics
- **L**: Open Learn, the technique guide with lessons and practice
- **Escape**:
  - Close modals (About, Help, etc.)
  - Close hint panel
  - Return to Game screen from any other screen. In a lesson or exercise, go back to the technique guide first
  - Clear selections in Game screen

These work on the game screen while the puzzle is not paused.

### Practice in Learn
Practice has its own board, so none of these keys touch your game:
- **Arrow Keys**, **Home**, **End**: Move between cells. **Tab** moves between the board, the digits and the buttons
- **1-9**: Choose the digit for the current cell, or mark it for removal. Press it again to take it back
- **Delete** or **Backspace**: Clear your answer in the current cell
- **Enter** on the board: Submit the answer
- **Ctrl + Z** / **Cmd + Z**: Undo the last change to the answer
- **Escape**: Back to the technique guide, then to the game

In a practice session the same keys work, and:
- **Tab** and **Enter** or **Space**: Choose a technique when you are asked which one applies, then Submit
- **Escape**: Leave the session. It stays where it was, and Learn offers to resume it

Letters typed into the technique search are text, not shortcuts.

### Review of a solve
The board is only for looking, so no key changes a game:
- **Arrow Keys**, **Home**, **End** on the board: Move between cells
- **Page Up** / **Page Down** on the board: Previous or next move
- **Tab**: Move between the board, the moves, the explanation and the moments
- **Escape**: Back to the finished game or to Progress. From a lesson or practice, back to the same place in the review

### Calendar of daily puzzles
With focus on a date:
- **Arrow Keys**: Move by a day or a week. Later dates are closed, so the furthest is today
- **Home** / **End**: Monday or Sunday of the same week
- **Page Up** / **Page Down**: The same day of the previous or next month
- **Tab**: Leave the dates; the card above the calendar opens the chosen one

## Play Modes

### Place Mode
- Cell first: select an empty cell, then a number to enter it
- Number first: with no empty cell selected, select a number, then click each cell that should receive it. Select it again or press **Escape** to stop
- With **Notes** on, the same flows toggle pencil marks instead

### Multi-Select Notes Mode (Multi)
- Select one or more numbers on the number bar
- Choose **Remove selected** (removes the selected candidates) or **Remove others** (removes all other candidates)
- Click a cell to apply the chosen action. The line above the buttons says what the next click will remove

## Notes

1. All shortcuts are disabled when typing in input fields or text areas to prevent conflicts
2. Keyboard shortcuts follow HoDoKu conventions for consistency with standard Sudoku software
3. The game is fully playable using only keyboard input
4. **F1-F9 keys**: Some browsers use F-keys for developer tools (e.g., F12) or other functions. If a browser shortcut conflicts, you may need to disable the browser's shortcut or use number keys 1-9 instead for filtering

## Tips

- Use **Ctrl + Arrow Keys** to quickly jump between unsolved cells
- Use **F1-F9** for quick number filtering and highlighting
- Use **H** to get a hint, and **L** to learn and practise the techniques behind it
- Use **Delete** / **Backspace** to erase a misplaced digit
- **Escape** is your universal "go back" key - use it to return to the game from any screen or modal
