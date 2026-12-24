import domain.*
import domain.review.EventKind
import i18n.LanguageConfig

/**
 * Extension functions for handling user input in SudokuApp.
 */

/**
 * A digit from the number pad or the keyboard.
 *
 * Place mode has two workflows. Cell first: with an empty cell selected the digit goes into that cell and
 * is not kept, so the next cell clicked is only selected. Number first: with no empty cell selected the
 * digit becomes active, and each empty cell clicked receives it until it is deselected.
 * The "keep number selected" preference keeps the digit active after cell-first entry as well.
 */
internal fun SudokuApp.handleNumberClick(num: Int, grid: SudokuGrid) {
    if (isPaused || hasOpenModal()) return
    when (playMode) {
        PlayMode.PLACE -> {
            val target = selectedCell?.let { grid.getCell(it) }?.takeIf { !it.isGiven && !it.isSolved }
            if (target != null) {
                selectedNumbers1.clear()
                if (keepNumberSelected) selectedNumbers1.add(num)
                enterNumber(target.index, num, grid)
            } else {
                val wasActive = num in selectedNumbers1
                selectedNumbers1.clear()
                if (!wasActive) selectedNumbers1.add(num)
            }
        }
        PlayMode.MULTI_SELECT_NOTES -> {
            // Multi-selection - toggle numbers
            if (num in selectedNumbers1) {
                selectedNumbers1.remove(num)
            } else {
                selectedNumbers1.add(num)
            }
        }
    }
    render()
}

/** Switch between placing, notes and multi-select notes. Entering or leaving multi-select drops the selection. */
internal fun SudokuApp.chooseEntryMode(mode: EntryMode) {
    val multi = playMode == PlayMode.MULTI_SELECT_NOTES
    if (multi != (mode == EntryMode.MULTI)) {
        playMode = if (mode == EntryMode.MULTI) PlayMode.MULTI_SELECT_NOTES else PlayMode.PLACE
        GameStateManager.setPlayMode(playMode)
        selectedNumbers1.clear()
        selectedCell = null
        if (highlightMode == HighlightMode.RCB_SELECTED && mode != EntryMode.NOTES) {
            highlightMode = HighlightMode.PENCIL
            GameStateManager.setHighlightMode(HighlightMode.PENCIL)
        }
    }
    isNotesMode = mode == EntryMode.NOTES
    marksRevealed = false
    render()
}

/** Whether pencil marks are on the board now. */
internal fun SudokuApp.marksShown(): Boolean = !(firstRun && showPresets) &&
    (marksDisplay == MarksDisplay.ALWAYS || marksRevealed ||
        isNotesMode || playMode == PlayMode.MULTI_SELECT_NOTES || showHints)

/** Whether Erase has something to clear. Marks that are not on show are left alone. */
internal fun SudokuApp.canErase(grid: SudokuGrid): Boolean {
    val cell = selectedCell?.let { grid.getCell(it) } ?: return false
    return !cell.isGiven && (cell.isSolved || cell.displayCandidates.isNotEmpty() && marksShown())
}

/** Put [num] into an empty cell, or toggle it as a pencil mark in notes mode. */
private fun SudokuApp.enterNumber(cellIndex: Int, num: Int, grid: SudokuGrid) {
    if (isNotesMode) {
        togglePencilMark(cellIndex, num, grid)
        return
    }
    val wasMistake = checkMistake(cellIndex, num)
    // R11 fix: Include previous note state for undo
    val previousCandidates = grid.getCell(cellIndex).displayCandidates.toSet()
    gameEngine.recordAction(gameEngine.createPlacementAction(cellIndex, num, previousCandidates))
    gameEngine.setCellValue(cellIndex, num)
    // The number pad retires a digit once all nine are placed, so it cannot stay active either
    if (gameEngine.getCurrentGrid().cells.count { it.value == num } >= 9) selectedNumbers1.remove(num)
    saveCurrentState()
    announceCell(cellIndex)
    if (wasMistake) showToast(LanguageConfig.getString("ui.toasts.wrongNumber"))
}

/** Toggle one pencil mark in an empty cell, as a single undoable step. */
internal fun SudokuApp.togglePencilMark(cellIndex: Int, num: Int, grid: SudokuGrid) {
    val isCandidatePresent = num in grid.getCell(cellIndex).displayCandidates
    val wasMistake = checkCandidateRemovalMistake(cellIndex, num, isCandidatePresent)
    // R11 fix: Record both eliminations and additions
    gameEngine.recordAction(
        if (isCandidatePresent) gameEngine.createEliminationAction(cellIndex, num)
        else gameEngine.createAddCandidateAction(cellIndex, num)
    )
    gameEngine.toggleCandidate(cellIndex, num)
    marksRevealed = true  // Ctrl+digit works outside notes mode, where the marks may be hidden
    saveCurrentState()
    announceCell(cellIndex)
    if (wasMistake) showToast(LanguageConfig.getString("ui.toasts.wrongCandidate"))
}

/**
 * Clear the selected cell: erase a placed value, or all pencil marks if empty.
 * Undoable. Given cells cannot be erased.
 */
internal fun SudokuApp.handleErase(grid: SudokuGrid) {
    if (isPaused || hasOpenModal()) return
    if (!canErase(grid)) {
        showToast(localized("ui.action.nothingToErase"))
        return
    }
    val cellIndex = selectedCell ?: return
    val cell = grid.getCell(cellIndex)

    if (cell.isSolved && cell.value != null) {
        val previous = cell.value!!
        gameEngine.recordAction(gameEngine.createClearAction(cellIndex, previous))
        gameEngine.setCellValue(cellIndex, null)
        saveCurrentState()
        announceCell(cellIndex)
        render()
        return
    }

    if (!cell.isSolved && cell.displayCandidates.isNotEmpty()) {
        val toRemove = cell.displayCandidates.toSet()
        // R11 fix: Group multi-note erase into one undo entry
        gameEngine.recordAction(gameEngine.createClearCandidatesAction(cellIndex, toRemove))
        toRemove.forEach { num ->
            gameEngine.toggleCandidate(cellIndex, num)
        }
        saveCurrentState()
        announceCell(cellIndex)
        render()
    }
}

internal fun SudokuApp.handleCellClick(cellIndex: Int, grid: SudokuGrid) {
    if (isPaused || hasOpenModal()) return
    val cell = grid.getCell(cellIndex)
    cursorCell = cellIndex

    if (playMode == PlayMode.PLACE) {
        val selectedNum = selectedNumbers1.singleOrNull()
        if (selectedNum != null && !cell.isGiven && !cell.isSolved) {
            selectedCell = null
            enterNumber(cellIndex, selectedNum, grid)
            render()
            return
        }

        selectedCell = cellIndex
        render()
        return
    }

    if (playMode == PlayMode.MULTI_SELECT_NOTES) {
        if (!cell.isGiven && !cell.isSolved && selectedNumbers1.isNotEmpty()) {
            val toRemove = cell.displayCandidates.filter {
                (it in selectedNumbers1) == (multiSelectAction == MultiSelectAction.CLEAR_SELECTED)
            }.toSet()
            if (toRemove.isNotEmpty()) {
                val hadMistake = toRemove.count { checkCandidateRemovalMistake(cellIndex, it, true) } > 0
                // R11 fix: Group multi-note gesture into one undo entry
                gameEngine.recordAction(gameEngine.createClearCandidatesAction(cellIndex, toRemove))
                toRemove.forEach { gameEngine.toggleCandidate(cellIndex, it) }
                saveCurrentState()
                announceCell(cellIndex)
                if (hadMistake) showToast(LanguageConfig.getString("ui.toasts.wrongCandidate"))
            }
        }
        render()
        return
    }
}

/**
 * Check if placing a value is a mistake, and count it. The caller saves the move, and the count with it.
 */
internal fun SudokuApp.checkMistake(cellIndex: Int, value: Int): Boolean {
    if (mistakeDetectionMode == MistakeDetectionMode.OFF) return false

    val isMistake = GameStateManager.isMistake(solution, cellIndex, value)
    if (isMistake) {
        currentGame = currentGame?.copy(mistakeCount = (currentGame?.mistakeCount ?: 0) + 1)
    }
    return isMistake
}

/**
 * Check if removing a candidate would be a mistake (removing the correct answer).
 */
internal fun SudokuApp.checkCandidateRemovalMistake(cellIndex: Int, candidate: Int, isCurrentlyPresent: Boolean): Boolean {
    if (candidateMode == CandidateMode.MANUAL) return false
    if (mistakeDetectionMode != MistakeDetectionMode.CANDIDATE) return false
    if (!isCurrentlyPresent) return false
    if (solution == null || cellIndex < 0 || cellIndex >= 81) return false
    val correctValue = solution!![cellIndex].digitToIntOrNull() ?: return false

    if (candidate == correctValue) {
        currentGame = currentGame?.copy(mistakeCount = (currentGame?.mistakeCount ?: 0) + 1)
        return true
    }
    return false
}

internal fun SudokuApp.handleUndo() {
    if (isPaused || hasOpenModal() || !gameEngine.canUndo()) return
    gameEngine.undoLastAction()
    saveCurrentState(kind = EventKind.UNDO)
    announce(localized("ui.a11y.undone"))
    render()
}
