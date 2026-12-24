import adapter.GameEngine
import adapter.STEP_SEPARATOR
import domain.*
import domain.getLocalizedDisplayName
import domain.review.EventKind
import i18n.LanguageConfig
import kotlinx.browser.document

/**
 * Extension functions for game lifecycle management in SudokuApp.
 */

/** True once the active puzzle is solved: its statistics are final until the board is edited again. */
internal fun SudokuApp.isGameCompleted(): Boolean = currentGame?.isCompleted == true

/** Close the hint panel together with its explanation and diagram state. */
internal fun SudokuApp.closeHints() {
    showHints = false
    selectedHintIndex = 0
    expandedHintIndex = null
    showExplanation = false
    explanationStepIndex = 0
    highlightedLinkIndex = null
    highlightedNodeCell = null
    highlightedNodeCandidate = null
    currentHintList = emptyList()
    hintStage = HintStage.AREA
    preparedHint = null
}

/** Close the hint panel at the player's request and return focus to the button that opened it. */
internal fun SudokuApp.dismissHints() {
    closeHints()
    focusRequest = "ui.controls.hint"
    render()
}

internal fun SudokuApp.showHint(index: Int) {
    selectedHintIndex = index
    hintStage = HintStage.AREA
    showHintStep(0)
    steppedHint()?.let { announce(it.title(HintStage.AREA) + ". " + it.text(HintStage.AREA)) }
}

internal fun SudokuApp.showHintStep(index: Int) {
    explanationStepIndex = index
    render()
}

/** Open or close the hint panel. Opening requests a fresh search and counts as one hint. */
internal fun SudokuApp.toggleHints() {
    if (showHints && !isLoadingHints) {
        dismissHints()
        return
    }
    if (isLoadingHints || isPaused || hasOpenModal() || isGameCompleted()) return
    if (candidateMode == CandidateMode.MANUAL) {
        // Say why there are none, and offer the way out
        requestCandidateMode(CandidateMode.AUTO, localized("ui.hintPanel.manualTitle"), localized("ui.hintPanel.manualMessage"))
        return
    }
    closeHints()
    openHints(counted = true)
}

/** Open the hint panel and search. The caller has checked that a search makes sense now. */
internal fun SudokuApp.openHints(counted: Boolean) {
    showHints = true
    selectedCell = null
    selectedNumbers1.clear()
    focusRequest = "hints"
    gameEngine.findAllTechniques()
    if (counted) saveCurrentState(newHint = true)
    render()
}

/** Hints have arrived: open the first explanation if the player likes to be guided, and say how many there are. */
internal fun SudokuApp.hintsReady() {
    if (showHints) {
        val count = gameEngine.getHints().size
        if (count > 0) currentGame?.takeIf { !it.counted && !it.isCompleted }?.let { ReviewStore.record(it, it, EventKind.HINT_SHOWN) }
        if (guidedHints && count > 0) showExplanation = true
        val problem = hintProblem(gameEngine.hintStatus)
        if (!isPaused) announce(listOfNotNull(problem,
            when {
                count == 0 -> localized("ui.hintPanel.none").takeIf { problem == null }
                problem != null -> localized("ui.hintStatus.simpleOnly")
                else -> localized("ui.hintPanel.found", "count" to count)
            },
            steppedHint()?.text(HintStage.AREA)).joinToString(" "))
    }
    render()
}

/** Ask before switching how pencil marks are managed, which resets the ones on the board. */
internal fun SudokuApp.requestCandidateMode(mode: CandidateMode, title: String, message: String) {
    confirmRequest = ConfirmRequest(title, message, localized(if (mode == CandidateMode.AUTO) "ui.controls.useAuto" else "ui.controls.useManual")) {
        applyCandidateMode(mode)
        render()
    }
    render()
}

internal fun SudokuApp.applyCandidateMode(mode: CandidateMode): Boolean {
    // A confirmation for this board cannot authorize clearing another tab's newer notes.
    newerSave()?.let {
        resumeGame(it)
        return false
    }
    candidateMode = mode
    GameStateManager.setCandidateMode(mode)
    resetPencilMarks()
    return true
}

/**
 * Forget everything that only made sense for the board on screen. Every path that replaces the board
 * goes through here. Preferences and play modes (highlighting, multi-select notes) are kept.
 */
internal fun SudokuApp.resetTransientState() {
    selectedCell = null
    selectedNumbers1.clear()
    isNotesMode = false
    closeHints()
    gameEngine.cancelHintRequest()
    isLoadingHints = false
    showCompletionModal = false
    completion = null
    showPuzzleInfoModal = false
    puzzleInfoTarget = null
    confirmRequest = null
    nextGameOffer = null
    showPresets = false
    learn.resumesGame = false
    learn.returnFocus = null
    learn.fromReview = false
    review = SolveReview()
    marksRevealed = false
    announcedMode = null
}

/** Bank the active puzzle's progress and play time before another puzzle takes its place. */
private fun SudokuApp.leaveCurrentGame() {
    if (currentGame != null) {
        saveCurrentState(passive = true)
        clearToast()
    }
    currentGame = null
    solution = null
}

/** Load givens, player values, pencil marks and undo history into the engine. */
private fun SudokuApp.restoreBoard(puzzleString: String, state: String, actionStack: List<String>) {
    val (values, userEliminations) = SavedGameState.parseStateString(state)
    gameEngine.loadPuzzle(puzzleString)
    gameEngine.setActionStack(actionStack)
    for (i in 0 until 81) {
        val given = puzzleString[i].digitToIntOrNull() ?: 0
        if (values[i] != 0 && values[i] != given) gameEngine.setCellValue(i, values[i])
        if (userEliminations[i].isNotEmpty()) gameEngine.setUserEliminations(i, userEliminations[i])
    }
}

/** Make [game] the active puzzle. The single entry point for new, resumed, imported and restarted games. */
private fun SudokuApp.activateGame(game: SavedGameState) {
    // A shared link can arrive through hashchange while the first-run choices are open.
    firstRun = false
    resetTransientState()
    restoreBoard(game.puzzleString, game.currentState, game.actionStack)
    // As the engine writes it, so that comparing a later save against it shows whether the board was played
    currentGame = game.copy(currentState = SavedGameState.createStateString(gameEngine.getCurrentGrid()))
    solution = game.solution
    GameStateManager.setCurrentGameId(game.puzzleId)

    accumulatedTime = game.elapsedTimeMs
    // A page opened in a background tab gets no event to pause it, so it starts paused
    isPaused = trackPlayTime && !game.isCompleted && document.asDynamic().hidden == true
    segmentStart = if (trackPlayTime && !game.isCompleted && !isPaused) clock() else null
    currentScreen = AppScreen.GAME

    // A solved board that was never recorded as complete (an import, or an interrupted save).
    if (!game.isCompleted && isBoardSolved()) saveCurrentState()
    render()
}

private fun SudokuApp.isBoardSolved(): Boolean =
    gameEngine.getCurrentGrid().let { it.isComplete && it.isValid }

/**
 * Start [puzzle], or continue it if it already has a saved game. Never replaces saved progress:
 * [requestRestart] is the only way to do that.
 *
 * @param boardId for a daily challenge, the library puzzle that [puzzle] is a copy of
 */
internal fun SudokuApp.startNewGame(puzzle: PuzzleDefinition, boardId: String = "") {
    GameStateManager.loadGame(puzzle.id)?.let {
        resumeGame(it)
        return
    }
    if (currentGame?.puzzleId == puzzle.id) {
        // Its saves are failing, so the only copy of its progress is the one in memory
        showActiveGame()
        return
    }
    if (SudokuGrid.fromString(puzzle.puzzleString) == null) return
    leaveCurrentGame()
    val game = GameStateManager.createNewGame(puzzle, puzzle.solution.takeUnless { puzzle.id.startsWith(CUSTOM_ID_PREFIX) })
        .copy(boardId = boardId)
    ReviewStore.forgetRunning(puzzle.id)  // Of a save that another version deleted
    GameStateManager.saveGame(game)
    activateGame(game)
    if (game.solution == null) verifySolution(game, announce = true)
}

/**
 * Open the daily challenge of [date]: continue or review it if it has a save, or else start it. The board comes from
 * the library, but the game is a separate one. Dates that have not begun here yet stay closed.
 */
internal fun SudokuApp.openDaily(date: CivilDate) {
    if (date > today()) return
    val challenge = DailySchedule.challenge(date) ?: return
    GameStateManager.loadGame(challenge.saveId)?.let {
        resumeGame(it)
        return
    }
    val screen = currentScreen
    val active = currentGame?.puzzleId
    PuzzleLibrary.retryIfEmpty(challenge.category)
    PuzzleLibrary.getPuzzlesForCategoryAsync(challenge.category) { puzzles ->
        // The player may have gone elsewhere while the library was loading
        if (currentScreen == screen && currentGame?.puzzleId == active) {
            val board = puzzles.find { it.id == challenge.boardId }
            if (board == null) showToast(localized("ui.daily.unavailable"))
            else startNewGame(board.copy(id = challenge.saveId, title = ""), boardId = board.id)
        }
    }
}

/** The title above the board: a daily challenge is named after its own date, even when finished later. */
internal fun gameTitle(game: SavedGameState): String =
    DailySchedule.dateOf(game.puzzleId)?.let { localized("ui.daily.gameTitle", "date" to shortDate(it)) } ?: game.title.trim()

/** Open a saved game. A completed one is shown as it was left, with its statistics untouched. */
internal fun SudokuApp.resumeGame(saved: SavedGameState) {
    if (SudokuGrid.fromString(saved.puzzleString) == null) return
    val active = currentGame
    if (active?.puzzleId != saved.puzzleId) {
        leaveCurrentGame()
    } else if (active.lastPlayedTimestamp > saved.lastPlayedTimestamp) {
        // Saves have been failing: the board in memory is ahead of the stored one
        showActiveGame()
        return
    }

    // Earlier versions stored an arbitrary solution for puzzles that have several, so recheck imports.
    val needsSolution = saved.solution == null || saved.puzzleId.startsWith(CUSTOM_ID_PREFIX)
    activateGame(if (needsSolution) saved.copy(solution = null) else saved)
    if (needsSolution) verifySolution(saved, announce = false)
}

/** Go back to the board that is already loaded. */
private fun SudokuApp.showActiveGame() {
    browserSelectedPuzzleId = null
    currentScreen = AppScreen.GAME
    if (isPaused) resumeGame() else render()
}

/** The stored record of the active puzzle, if another tab has played it since this one last did. */
internal fun SudokuApp.newerSave(): SavedGameState? = currentGame?.let { game ->
    GameStateManager.loadGame(game.puzzleId)?.takeIf { it.lastPlayedTimestamp > game.lastPlayedTimestamp }
}

private const val CUSTOM_ID_PREFIX = "custom_"

/** Find the unique solution used for mistake checking. Without one, no placement is called a mistake. */
private fun SudokuApp.verifySolution(game: SavedGameState, announce: Boolean) {
    val solver = GameEngine()
    solver.loadPuzzle(game.puzzleString)
    solver.getSolutionString { found ->
        // Re-read the record: it may have progressed or been deleted since the request.
        GameStateManager.loadGame(game.puzzleId)?.let {
            if (it.solution != found) GameStateManager.saveGame(it.copy(solution = found))
        }
        if (currentGame?.puzzleId == game.puzzleId) {
            solution = found
            currentGame = currentGame?.copy(solution = found)
            render()
            if (announce && mistakeDetectionMode != MistakeDetectionMode.OFF) {
                showToast(LanguageConfig.getString(
                    if (found != null) "ui.toasts.solutionReady" else "ui.toasts.solutionUnverified"))
            }
        }
    }
}

/**
 * Start an unstarted puzzle of the default difficulty. When none remain, open the puzzle browser so the
 * player can choose, unless they are just leaving a menu ([offerBrowser] false).
 */
internal fun SudokuApp.startDefaultGame(offerBrowser: Boolean = true, category: DifficultyCategory = DifficultyCategory.EASY) {
    PuzzleLibrary.getPuzzlesForCategoryAsync(category) { puzzles ->
        // The player may have opened a puzzle or a menu while the library was loading.
        if (currentGame == null && currentScreen == AppScreen.GAME) {
            val puzzle = unstartedPuzzles(puzzles, GameStateManager.loadAllGames().keys).randomOrNull()
            when {
                puzzle != null -> startNewGame(puzzle)
                puzzles.isEmpty() || !offerBrowser -> render()
                else -> {
                    selectedCategory = category
                    currentScreen = AppScreen.PUZZLE_BROWSER
                    render()
                    showToast(categoryString("ui.toasts.noUnstarted", category))
                }
            }
        }
    }
}

/** Leave a menu screen. If the active game was deleted meanwhile, a new one takes its place. */
internal fun SudokuApp.returnToGame() {
    browserSelectedPuzzleId = null
    currentScreen = AppScreen.GAME
    if (currentGame == null) startDefaultGame(offerBrowser = false) else render()
}

/** Ask before discarding progress; a saved game with none is simply opened. */
internal fun SudokuApp.requestRestart(puzzleId: String, openAfter: Boolean) {
    val saved = GameStateManager.loadGame(puzzleId) ?: return
    if (!hasProgress(saved)) {
        restartPuzzle(puzzleId, openAfter)
        return
    }
    confirmRequest = ConfirmRequest(
        title = LanguageConfig.getString("ui.modals.restart.title"),
        message = LanguageConfig.getString("ui.modals.restart.message"),
        confirmLabel = LanguageConfig.getString("ui.modals.restart.confirm"),
        onConfirm = {
            // The confirmation only covers the progress visible when the dialog opened.
            val latest = GameStateManager.loadGame(puzzleId)
            when {
                latest == null -> render()
                latest.lastPlayedTimestamp != saved.lastPlayedTimestamp -> resumeGame(latest)
                else -> restartPuzzle(puzzleId, openAfter)
            }
        }
    )
    render()
}

private fun hasProgress(saved: SavedGameState): Boolean =
    saved.isCompleted || saved.actionStack.isNotEmpty() || saved.elapsedTimeMs > 0 ||
        saved.mistakeCount > 0 || saved.hintCount > 0 ||
        saved.currentState != GameStateManager.initialCurrentStateString(saved.puzzleString)

/**
 * Remove a saved game. If it is the active one, the board goes too, so a later save cannot revive it. Its results
 * are stored separately and stay.
 */
internal fun SudokuApp.deleteSavedGame(puzzleId: String) {
    PlayHistory.importFinishedGames()  // In case that failed at the start: afterwards it would be too late
    GameStateManager.deleteGame(puzzleId)
    ReviewStore.forgetRunning(puzzleId)
    if (currentGame?.puzzleId != puzzleId) return
    currentGame = null
    solution = null
    accumulatedTime = 0L
    segmentStart = null
    isPaused = false
    resetTransientState()
    gameEngine.loadPuzzle("0".repeat(81))
    GameStateManager.setCurrentGameId(null)
}

/**
 * Recalculate the active puzzle's pencil marks for the current candidate mode, keeping placed digits.
 * Undo history keeps its placements; pencil-mark steps no longer apply to the new marks.
 */
internal fun SudokuApp.resetPencilMarks() {
    newerSave()?.let {
        currentGame = it
        accumulatedTime = it.elapsedTimeMs
        restoreBoard(it.puzzleString, it.currentState, it.actionStack)
        if (it.isCompleted) isPaused = false
    }
    val game = currentGame ?: return
    if (game.isCompleted) return
    val values = SavedGameState.createStateString(gameEngine.getCurrentGrid()).take(81)
    val marks = GameStateManager.initialCurrentStateString("")
    val eliminated = if (candidateMode == CandidateMode.MANUAL) (1..9).joinToString(",") else ""
    val history = gameEngine.getActionStack().mapNotNull { action ->
        when {
            '>' in action -> null  // Also a hint that only removed marks
            // An applied hint can hold several placements
            '=' in action -> action.split(STEP_SEPARATOR).joinToString(STEP_SEPARATOR) { it.substringBefore(';') + ";e:$eliminated" }
            else -> action
        }
    }
    resetTransientState()
    restoreBoard(game.puzzleString, values + marks, history)
    saveCurrentState(kind = EventKind.NOTES_RESET)
}

/**
 * Import a game from a puzzle string (81, 810, 891 chars, or Sudoku Coach format)
 */
internal fun SudokuApp.importGameFromString(rawInput: String, fromUrl: Boolean = false): Boolean {
    val text = rawInput.trim()
    val isCoachImport = text.startsWith("SCv7_32_")

    // Check if it's Sudoku Coach format
    val importResult = if (isCoachImport) {
        helpers.importExport.SudokuCoachFormat.importFromSudokuCoach(text)
    } else {
        val cleaned = text.trim().replace("\\s+".toRegex(), "")
        if (!PuzzleStringParser.isValidPuzzleString(cleaned)) {
            showToast(if (fromUrl) "Invalid shared game link" else "Invalid puzzle string")
            return false
        }

        // 729 = notes-only (no leading value grid); otherwise normalize '.' in first 81 value chars
        val normalized = if (cleaned.length == 729) cleaned
        else cleaned.take(81).map { if (it == '.') '0' else it }.joinToString("") + cleaned.drop(81)
        val basicImport = SavedGameState.parseImportStateString(normalized)
        // Convert to ImportResult format
        if (basicImport != null) {
            val (values, userEliminations, originalPuzzle) = basicImport
            helpers.importExport.SudokuCoachFormat.ImportResult(
                values = values,
                userEliminations = userEliminations,
                originalPuzzle = originalPuzzle
            )
        } else {
            null
        }
    }
    
    if (importResult == null) {
        showToast(if (fromUrl) "❌ Invalid shared game link" else "❌ Failed to parse import string")
        return false
    }

    val values = importResult.values
    val userEliminations = importResult.userEliminations
    val originalPuzzleStr = importResult.originalPuzzle

    if (SudokuGrid.fromString(originalPuzzleStr)?.isValid != true) {
        showToast("Invalid puzzle givens")
        return false
    }
    val hasStateData = (0 until 81).any { i ->
        val given = originalPuzzleStr[i].digitToIntOrNull() ?: 0
        (values[i] != 0 && values[i] != given) || userEliminations[i].isNotEmpty()
    }
    leaveCurrentGame()

    val metadataImportLocks = if (isCoachImport) {
        MetadataImportLocks(
            title = importResult.title.isNotBlank(),
            author = importResult.author.isNotBlank(),
            authorContact = importResult.authorContact.isNotBlank(),
            description = importResult.description.isNotBlank()
        )
    } else {
        MetadataImportLocks()
    }

    // Create initial puzzle definition with metadata from import
    val taken = GameStateManager.loadAllGames().keys + GameStateManager.loadCustomPuzzles().map { it.id }
    val puzzleId = generateSequence(currentTimeMillis()) { it + 1 }
        .map { "$CUSTOM_ID_PREFIX$it" }.first { it !in taken }
    val puzzle = PuzzleDefinition(
        id = puzzleId,
        puzzleString = originalPuzzleStr,
        difficulty = 0f,
        category = DifficultyCategory.CUSTOM,
        title = importResult.title,
        author = importResult.author,
        authorContact = importResult.authorContact,
        description = importResult.description,
        metadataImportLocks = metadataImportLocks
    )
    
    // Save custom puzzle immediately so it appears in Custom section
    GameStateManager.saveCustomPuzzle(puzzle)

    // Create saved game with elimination format and metadata
    val cellValues = (0 until 81).joinToString("") { i ->
        "${(originalPuzzleStr[i].digitToIntOrNull() ?: 0).takeIf { it != 0 } ?: values[i]}"
    }
    val state = cellValues + userEliminations.joinToString("") { eliminated ->
        (1..9).joinToString("") { if (it in eliminated) "1" else "0" }
    }
    val played = hasStateData || importResult.playTimeMs > 0 || importResult.mistakes > 0 || importResult.hints > 0
    val game = SavedGameState(
        puzzleId = puzzle.id,
        puzzleString = originalPuzzleStr,
        currentState = state,
        solution = null,
        category = DifficultyCategory.CUSTOM,
        difficulty = 0f,
        elapsedTimeMs = importResult.playTimeMs,
        mistakeCount = importResult.mistakes,
        hintCount = importResult.hints,
        isCompleted = false,
        lastPlayedTimestamp = currentTimeMillis(),
        title = importResult.title,
        author = importResult.author,
        authorContact = importResult.authorContact,
        description = importResult.description,
        metadataImportLocks = metadataImportLocks,
        attempt = PlayHistory.nextAttempt(puzzle.id),
        // Solved before it got here, so there is no result to record
        counted = SudokuGrid.fromString(cellValues)?.let { it.isComplete && it.isValid } == true,
        // Nobody can tell how imported digits came about, or how long they took
        mistakesChecked = !played,
        importedProgress = played
    )
    GameStateManager.saveGame(game)
    importDraft = ""
    activateGame(game)

    val successMessage = when {
        fromUrl -> "✓ Shared game loaded!"
        hasStateData -> "✓ Full state imported!"
        else -> "✓ Puzzle loaded and saved to Custom!"
    }
    showToast(successMessage)
    verifySolution(game, announce = false)
    
    // Grade puzzle difficulty in background (async)
    if (isBackendAvailable) {
        gameEngine.gradePuzzle(
            puzzleString = originalPuzzleStr,
            onComplete = { difficulty, solutionStr, techniques ->
                if (difficulty > 0) {
                    val existingPuzzle = GameStateManager.loadCustomPuzzles().find { it.id == puzzle.id }
                    if (existingPuzzle != null) {
                        val category = DifficultyCategory.fromDifficulty(difficulty.toFloat())
                        GameStateManager.saveCustomPuzzle(existingPuzzle.copy(
                            difficulty = difficulty.toFloat(), category = category,
                            solution = solutionStr, techniques = techniques
                        ))
                        val saved = GameStateManager.loadGame(puzzle.id)
                        if (saved != null) {
                            val verified = solutionStr ?: saved.solution
                            val updated = saved.copy(difficulty = difficulty.toFloat(), category = category, solution = verified)
                            GameStateManager.saveGame(updated)
                            if (currentGame?.puzzleId == puzzle.id) {
                                currentGame = currentGame?.copy(difficulty = updated.difficulty, category = category, solution = verified)
                                solution = verified
                                render()
                                showToast("✓ Graded as ${category.getLocalizedDisplayName()} (difficulty: $difficulty)")
                            }
                        }
                    }
                }
            }
        )
    }
    
    return true
}

/**
 * Persist metadata from Puzzle Browser details. Respects import locks per field.
 * Updates custom puzzle entry when present; always updates saved game when present.
 */
internal fun SudokuApp.savePuzzleBrowserMetadata(
    puzzleId: String,
    title: String,
    author: String,
    authorContact: String,
    description: String
) {
    val saved = GameStateManager.loadGame(puzzleId)
    val customPuzzle = GameStateManager.loadCustomPuzzles().find { it.id == puzzleId }
    val locks = saved?.metadataImportLocks ?: customPuzzle?.metadataImportLocks ?: MetadataImportLocks()
    if (customPuzzle != null) {
        val updated = customPuzzle.copy(
            title = if (locks.title) customPuzzle.title else title,
            author = if (locks.author) customPuzzle.author else author,
            authorContact = if (locks.authorContact) customPuzzle.authorContact else authorContact,
            description = if (locks.description) customPuzzle.description else description
        )
        GameStateManager.saveCustomPuzzle(updated)
    }
    if (saved != null) {
        val updatedGame = saved.copy(
            title = if (locks.title) saved.title else title,
            author = if (locks.author) saved.author else author,
            authorContact = if (locks.authorContact) saved.authorContact else authorContact,
            description = if (locks.description) saved.description else description
        )
        GameStateManager.saveGame(updatedGame)
        if (currentGame?.puzzleId == puzzleId) {
            // Details only: this tab's board may be older than the stored one, and must stay recognisably so
            currentGame = currentGame?.copy(title = updatedGame.title, author = updatedGame.author,
                authorContact = updatedGame.authorContact, description = updatedGame.description)
        }
    }
    showToast(LanguageConfig.getString("ui.puzzleBrowser.metadataSaved"))
    render()
}

/**
 * Reset saved progress to the givens and begin a new attempt, keeping metadata and earlier results. Confirm first:
 * see [requestRestart].
 */
private fun SudokuApp.restartPuzzle(puzzleId: String, openAfter: Boolean) {
    PlayHistory.importFinishedGames()
    PlayHistory.retryUnstored()
    val saved = GameStateManager.loadGame(puzzleId) ?: return
    // Newer than every other copy of the game, even if the device clock has been set back since
    val replaced = maxOf(saved.lastPlayedTimestamp, currentGame?.takeIf { it.puzzleId == puzzleId }?.lastPlayedTimestamp ?: 0L)
    val reset = saved.copy(
        currentState = GameStateManager.initialCurrentStateString(saved.puzzleString),
        elapsedTimeMs = 0L,
        mistakeCount = 0,
        hintCount = 0,
        isCompleted = false,
        actionStack = emptyList(),
        timeUntracked = false,
        attempt = maxOf(saved.attempt + 1, PlayHistory.nextAttempt(puzzleId)),
        counted = false,
        mistakesChecked = true,
        importedProgress = false,
        unstoredResult = null,
        lastPlayedTimestamp = GameStateManager.nextPlayTimestamp(replaced)
    )
    ReviewStore.forgetRunning(puzzleId)
    GameStateManager.saveGame(reset)
    if (openAfter || currentGame?.puzzleId == puzzleId) resumeGame(reset) else render()
    showToast(LanguageConfig.getString("ui.puzzleBrowser.resetDone"))
}

/**
 * Commit the board to storage. Call after every change to a cell value or pencil mark.
 *
 * This is also the one place a puzzle becomes complete: the clock stops, the final time is saved and the
 * completion modal opens. While the board stays solved later calls change nothing, so the statistics are
 * final. Undoing or erasing a digit reopens the puzzle; its clock continues from the recorded time, without
 * the time spent looking at the finished board. Solving it again completes it again, but the attempt has had its
 * result: see [completeAttempt].
 *
 * @param passive a save that accompanies leaving rather than playing; it never replaces newer progress
 *   (saved by another tab) or brings back a deleted game
 * @param kind what changed the board, for looking back at the solve later
 */
internal fun SudokuApp.saveCurrentState(newHint: Boolean = false, passive: Boolean = false, kind: EventKind = EventKind.MOVE) {
    val game = currentGame ?: return
    val solved = isBoardSolved()
    if (game.isCompleted && (solved || passive)) return
    if (!passive) newerSave()?.let {
        // A move on an outdated board must not replace what another tab saved: show that instead
        resumeGame(it)
        return
    }

    accumulatedTime = elapsedPlayTime()
    segmentStart = if (trackPlayTime && !isPaused && !solved) clock() else null

    if (passive && !GameStateManager.isLatest(game)) return

    val updated = GameStateManager.updateGameState(
        currentGame = game,
        grid = gameEngine.getCurrentGrid(),
        actionStack = gameEngine.getActionStack(),
        newHint = newHint
    ).copy(elapsedTimeMs = accumulatedTime)
    val played = updated.currentState != game.currentState
    val next = updated.copy(
        timeUntracked = game.timeUntracked || (played && !trackPlayTime),
        mistakesChecked = if (played && (mistakeDetectionMode == MistakeDetectionMode.OFF || solution == null)) false else game.mistakesChecked,
        // A finished board that is opened again, also one from an earlier version, has already had its result
        counted = game.counted || game.isCompleted
    )
    if (!next.counted) ReviewStore.record(game, next, if (newHint) EventKind.HINT_REQUESTED else kind)
    currentGame = if (solved) completeAttempt(next) else next
    GameStateManager.saveGame(currentGame!!)

    if (solved) {
        isPaused = false
        selectedCell = null
        selectedNumbers1.clear()
        closeHints()
        showCompletionModal = true
    }
}

/** What the completion dialog adds to the figures of the game itself. */
internal class Completion(val improvementMs: Long?, val streak: Streak?)

/**
 * Record the result of the attempt that just ended, once. The result is stored before the game: if that is
 * interrupted the last move is missing, and making it again finds the result already there.
 */
private fun SudokuApp.completeAttempt(game: SavedGameState): SavedGameState {
    completion = null
    if (game.counted) return game
    // Restarting or reopening a fully given import never requires a move.
    if (game.puzzleString.all { it in '1'..'9' }) return game.copy(counted = true)
    val date = today()
    val result = resultOf(game, currentTimeMillis(), date, PlayHistory.generation())
    val improvement = PlayHistory.improvementOf(result)
    val recorded = PlayHistory.record(result)
    ReviewStore.finish(game, result.completedOn, recordedBefore = recorded == PlayHistory.Recorded.ALREADY_THERE)
    if (recorded == PlayHistory.Recorded.ALREADY_THERE) return game.copy(counted = true)
    val onTime = result.dailyDate != null && result.dailyDate == result.completedOn
    completion = Completion(
        improvementMs = improvement.takeIf { showTimer },
        streak = if (showStreak && onTime) streak(PlayHistory.load().list + result, date) else null
    )
    return game.copy(counted = true, unstoredResult = result.takeIf { recorded == PlayHistory.Recorded.FAILED })
}

/**
 * Call before switching away from the game screen while a puzzle is active.
 * Persists progress and, when play time tracking is on, leaves the game paused so the board is blocked until resume.
 */
internal fun SudokuApp.prepareLeaveGameScreen() {
    if (currentGame == null) return
    stopHintSearch()
    if (trackPlayTime && !isPaused && !isGameCompleted()) pauseGame() else saveCurrentState(passive = true)
}

/**
 * Move on from a finished puzzle: the next unstarted one, or a choice when the category has none left. After a daily
 * challenge this goes on in the library, with another board than the one just solved.
 */
internal fun SudokuApp.loadNextUncompletedGame(category: DifficultyCategory) {
    val finishedId = currentGame?.puzzleId
    PuzzleLibrary.getPuzzlesForCategoryAsync(category) { puzzles ->
        if (currentGame?.puzzleId == finishedId && currentScreen == AppScreen.GAME) {
            val saved = GameStateManager.loadAllGames()
            val next = unstartedPuzzles(puzzles, saved.keys + currentGame?.boardId.orEmpty()).firstOrNull()
            if (next != null) {
                startNewGame(next)
            } else if (puzzles.isEmpty() && category != DifficultyCategory.CUSTOM) {
                selectedCategory = category
                currentScreen = AppScreen.PUZZLE_BROWSER
                render()
                showToast(LanguageConfig.getString("ui.puzzleBrowser.noPuzzlesAvailable"))
            } else {
                val resumable = saved.values
                    .filter { !it.isCompleted && it.category == category && it.puzzleId != finishedId }
                    .maxByOrNull { it.lastPlayedTimestamp }
                nextGameOffer = NextGameOffer(
                    category = category,
                    allCompleted = puzzles.isNotEmpty() && puzzles.all { saved[it.id]?.isCompleted == true },
                    resumable = resumable,
                    suggestion = categoriesToTryAfter(category).firstNotNullOfOrNull {
                        unstartedPuzzles(PuzzleLibrary.getPuzzlesForCategory(it), saved.keys).firstOrNull()
                    }
                )
                render()
            }
        }
    }
}

/** Play time so far. Time only accrues while a segment is open, so pauses and finished puzzles add nothing. */
internal fun SudokuApp.elapsedPlayTime(now: Long = clock()): Long =
    accumulatedTime + (segmentStart?.let { (now - it).coerceAtLeast(0L) } ?: 0L)

/** The clock as shown above the board. */
internal fun SudokuApp.displayedPlayTime(): String {
    val game = currentGame
    return when {
        game != null && game.isCompleted -> recordedTime(game.elapsedTimeMs, true, game.timeUntracked)
        !trackPlayTime -> formatTime(0L)
        else -> formatTime(elapsedPlayTime())
    }
}

/** A saved play time, or "not tracked" where the number would not be a real solve time. */
internal fun SudokuApp.recordedTime(elapsedMs: Long, completed: Boolean, untracked: Boolean): String =
    if (completed && (untracked || elapsedMs == 0L)) LanguageConfig.getString("ui.modals.completion.timeNotTracked")
    else writtenDuration(elapsedMs)
