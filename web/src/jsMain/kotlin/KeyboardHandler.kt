import domain.SudokuGrid
import kotlinx.browser.document
import org.w3c.dom.asList

/**
 * Keyboard handling functions extracted from SudokuApp
 */

class KeyboardHandler {
    companion object {
        fun handleKeyPress(
            app: SudokuApp,
            key: String,
            ctrlKey: Boolean,
            shiftKey: Boolean,
            altKey: Boolean,
            metaKey: Boolean,
            grid: SudokuGrid,
            event: dynamic
        ): Boolean {
            if (app.hasOpenModal()) return false
            // Handle Escape - always works regardless of screen
            if (key.lowercase() == "escape") {
                if (app.currentScreen == AppScreen.GAME && app.showExplanation) {
                    app.showExplanation = false
                    app.explanationStepIndex = 0
                    app.focusRequest = "hints"
                    app.render()
                    return true
                }
                if (app.currentScreen == AppScreen.LEARN) {
                    app.learnBack()
                    return true
                }
                if (app.currentScreen == AppScreen.REVIEW) {
                    app.leaveReview()
                    return true
                }
                if (app.currentScreen != AppScreen.GAME) {
                    app.returnToGame()
                    return true
                }
                if (app.showHints) {
                    app.dismissHints()
                    return true
                }
                // Clear selections in game screen
                app.selectedNumbers1.clear()
                app.selectedCell = null
                app.render()
                return true
            }

            // Handle screen-specific shortcuts
            when (app.currentScreen) {
                AppScreen.GAME -> {
                    return handleGameScreenKeys(app, key, ctrlKey, shiftKey, altKey, metaKey, grid, event)
                }
                AppScreen.PUZZLE_BROWSER -> {
                    return handlePuzzleBrowserKeys(app, key, ctrlKey, shiftKey, altKey, metaKey, grid, event)
                }
                AppScreen.IMPORT_EXPORT -> {
                    return handleImportExportKeys(app, key, ctrlKey, shiftKey, altKey, metaKey, grid, event)
                }
                AppScreen.SETTINGS -> {
                    return handleSettingsKeys(app, key, ctrlKey, shiftKey, altKey, metaKey, grid, event)
                }
                AppScreen.DAILY -> {
                    if (ctrlKey || shiftKey || altKey || metaKey) return false
                    return app.handleCalendarKey(key, document.activeElement?.getAttribute("data-key")?.takeIf { it.startsWith("day-") }?.removePrefix("day-"))
                }
                AppScreen.PROGRESS -> return false
                AppScreen.LEARN -> return app.handleLearnKey(key, ctrlKey || metaKey, shiftKey, altKey)
                AppScreen.REVIEW -> return app.handleReviewKey(key, ctrlKey || metaKey || shiftKey || altKey)
            }
            return false
        }

        private fun handleGameScreenKeys(
            app: SudokuApp,
            key: String,
            ctrlKey: Boolean,
            shiftKey: Boolean,
            altKey: Boolean,
            metaKey: Boolean,
            grid: SudokuGrid,
            event: dynamic
        ): Boolean {
            // R10 fix: Gate gameplay mutations on interaction state
            
            // If paused, only allow pause/resume commands (space or p)
            if (app.isPaused && app.trackPlayTime) {
                if (key == " " || key == "p") {
                    app.resumeGame()
                    return true
                }
                return false  // Block all other keyboard input while paused
            }
            
            // Hint navigation takes priority when hints are shown
            // unless the player has moved focus to the board
            val focused = document.activeElement?.takeIf { it.classList.contains("cell") }
            val inGrid = focused != null
            // Assistive technology can focus any cell directly; continue from there
            if (focused != null) document.querySelectorAll(".cell").asList().indexOf(focused).takeIf { it >= 0 && it != app.cursorCell }?.let {
                app.selectedCell = null
                app.cursorCell = it
            }
            if (app.showHints && !inGrid && (key == "ArrowUp" || key == "ArrowDown" || key == "PageUp" || key == "PageDown")) {
                val last = app.gameEngine.getHints().lastIndex
                val target = when (key) {
                    "ArrowUp" -> app.selectedHintIndex - 1
                    "ArrowDown" -> app.selectedHintIndex + 1
                    "PageUp" -> 0
                    else -> last
                }
                if (target in 0..last) app.showHint(target)
                return true
            }

            // Move between cells
            val current = app.selectedCell ?: app.cursorCell
            when (key) {
                "ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight" -> return handleArrowNavigation(app, key, ctrlKey, grid)
                "Home" -> return moveTo(app, if (ctrlKey) 0 else current / 9 * 9)
                "End" -> return moveTo(app, if (ctrlKey) 80 else current / 9 * 9 + 8)
                "Enter" -> if (inGrid) {
                    app.handleCellClick(app.cursorCell, grid)
                    return true
                }
            }

            // Handle F1-F9 for filter digits (similar to HoDoKu)
            if (key.startsWith("F") && key.length == 2) {
                val fNum = key.substring(1).toIntOrNull()
                if (fNum != null && fNum in 1..9) {
                    if (fNum in app.selectedNumbers1) {
                        app.selectedNumbers1.remove(fNum)
                    } else {
                        if (app.playMode == PlayMode.PLACE) app.selectedNumbers1.clear()
                        app.selectedNumbers1.add(fNum)
                    }
                    app.render()
                    return true
                }
            }

            // Ctrl/Cmd+Z: Undo
            if ((ctrlKey || metaKey) && key.lowercase() == "z" && !shiftKey) {
                if (app.gameEngine.canUndo()) {
                    app.handleUndo()
                    return true
                }
            }

            // Delete / Backspace: erase selected cell
            if (key == "Delete" || key == "Backspace") {
                app.handleErase(grid)
                return true
            }

            // Handle number keys 1-9
            val num = key.toIntOrNull()
            if (num != null && num in 1..9) {
                if (ctrlKey) {
                    // Ctrl+number: Toggle candidate (pencil mark)
                    app.selectedCell?.let { cellIndex ->
                        val cell = grid.getCell(cellIndex)
                        if (!cell.isGiven && !cell.isSolved) {
                            app.togglePencilMark(cellIndex, num, grid)
                            app.render()
                            return true
                        }
                    }
                } else {
                    // Regular number: Handle based on play mode
                    app.handleNumberClick(num, grid)
                    return true
                }
            }

            // Handle other keys
            when (key.lowercase()) {
                "n" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        app.chooseEntryMode(if (app.isNotesMode) EntryMode.PLACE else EntryMode.NOTES)
                        return true
                    }
                }
                "h" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        app.toggleHints()
                        return true
                    }
                }
                "p" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // Toggle pause (R10 fix)
                        app.togglePause()
                        return true
                    }
                }
                " " -> {
                    // Space: If a filter (selected number) is set, toggle the candidate
                    app.selectedCell?.let { cellIndex ->
                        val num = app.selectedNumbers1.singleOrNull()
                        if (num != null) {
                            val cell = grid.getCell(cellIndex)
                            if (!cell.isGiven && !cell.isSolved) {
                                app.togglePencilMark(cellIndex, num, grid)
                                app.render()
                                return true
                            }
                        }
                    }
                }
            }

            // Screen navigation shortcuts
            when (key.lowercase()) {
                "m" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // M: Open menu/settings
                        app.prepareLeaveGameScreen()
                        app.currentScreen = AppScreen.SETTINGS
                        app.render()
                        return true
                    }
                }
                "b" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // B: Open puzzle browser
                        app.prepareLeaveGameScreen()
                        app.currentScreen = AppScreen.PUZZLE_BROWSER
                        app.render()
                        return true
                    }
                }
                "t" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // T: Open the daily challenges
                        app.openScreen(AppScreen.DAILY)
                        return true
                    }
                }
                "s" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // S: Open statistics
                        app.openScreen(AppScreen.PROGRESS)
                        return true
                    }
                }
                "l" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // L: Open the technique guide
                        app.openLearn()
                        return true
                    }
                }
                "i" -> {
                    if (!ctrlKey && !shiftKey && !altKey && !metaKey) {
                        // I: Open import/export
                        app.prepareLeaveGameScreen()
                        app.currentScreen = AppScreen.IMPORT_EXPORT
                        app.render()
                        return true
                    }
                }
            }

            return false
        }

        private fun moveTo(app: SudokuApp, cell: Int): Boolean {
            app.selectedCell = cell
            app.focusRequest = "cell"
            app.render()
            return true
        }

        /** Wraps around at the edges. With Ctrl, stops only at cells that are still open. */
        private fun handleArrowNavigation(app: SudokuApp, key: String, ctrlKey: Boolean, grid: SudokuGrid): Boolean {
            val current = app.selectedCell ?: app.cursorCell
            val row = current / 9
            val col = current % 9
            val (down, right) = when (key) {
                "ArrowUp" -> -1 to 0
                "ArrowDown" -> 1 to 0
                "ArrowLeft" -> 0 to -1
                else -> 0 to 1
            }
            return moveTo(app, if (ctrlKey) findNextUnsolvedCell(app, row, col, down, right, grid)
                else (row + down + 9) % 9 * 9 + (col + right + 9) % 9)
        }

        private fun findNextUnsolvedCell(app: SudokuApp, startRow: Int, startCol: Int, rowDelta: Int, colDelta: Int, grid: SudokuGrid): Int {
            var row = startRow
            var col = startCol
            var attempts = 0

            while (attempts < 81) {
                row = (row + rowDelta + 9) % 9
                col = (col + colDelta + 9) % 9
                val cellIndex = row * 9 + col
                val cell = grid.getCell(cellIndex)

                if (!cell.isGiven && !cell.isSolved) {
                    return cellIndex
                }

                attempts++
                // If we've wrapped around to the starting position, stop
                if (row == startRow && col == startCol) {
                    break
                }
            }

            // If no unsolved found, return current position
            return startRow * 9 + startCol
        }

        private fun handlePuzzleBrowserKeys(app: SudokuApp, key: String, ctrlKey: Boolean, shiftKey: Boolean, altKey: Boolean, metaKey: Boolean, grid: SudokuGrid, event: dynamic): Boolean {
            // Arrow keys for navigation in puzzle list
            when (key) {
                "ArrowUp", "ArrowDown" -> {
                    // Could be used for puzzle list navigation in future
                    return false
                }
            }

            // Escape already handled at top level
            return false
        }

        private fun handleImportExportKeys(app: SudokuApp, key: String, ctrlKey: Boolean, shiftKey: Boolean, altKey: Boolean, metaKey: Boolean, grid: SudokuGrid, event: dynamic): Boolean {
            // Escape already handled at top level
            return false
        }

        private fun handleSettingsKeys(app: SudokuApp, key: String, ctrlKey: Boolean, shiftKey: Boolean, altKey: Boolean, metaKey: Boolean, grid: SudokuGrid, event: dynamic): Boolean {
            // Escape already handled at top level
            return false
        }
    }
}
