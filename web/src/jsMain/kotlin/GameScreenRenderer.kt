import domain.DailySchedule
import kotlinx.browser.window
import adapter.ExplanationStepDto
import adapter.TechniqueMatchInfo
import domain.*
import domain.getLocalizedDisplayName
import kotlinx.browser.document
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import view.*

internal fun SudokuApp.renderGameScreen() {
    val grid = gameEngine.getCurrentGrid()
    val game = currentGame
    val title = game?.let(::gameTitle).orEmpty()
    document.title = if (title.isEmpty()) "Nice Sudoku" else "Nice Sudoku - $title"

    val paused = isPaused && trackPlayTime
    val hints = if (showHints) gameEngine.getHints() else emptyList()
    val stepped = steppedHint()
    currentHintList = if (stepped == null) hints else emptyList()  // Cache for event delegation
    val selectedHint = if (stepped == null) hints.getOrNull(selectedHintIndex) else null
    val boardHint = if (stepped == null) selectedHint else stepped.boardHint(hintStage)
    val sidebar = currentLayout().hintSidebar
    renderedSidebar = sidebar
    // The card always explains the selected hint; the sidebar lists the hints until one is opened
    val step = if (stepped != null) stepped.boardStep(hintStage)
        else selectedHint?.takeIf { showExplanation || !sidebar }?.explanationSteps?.getOrNull(explanationStepIndex)

    appRoot.append {
        div("game-wrapper") {
            attributes["data-screen"] = "game"
            main("game") {
                gameHeader(this@renderGameScreen, title, paused)

                div("board-area") {
                    div("sudoku-grid-container${if (paused) " paused" else ""}${if (isNotesMode) " notes-mode" else ""}") {
                        attributes["dir"] = "ltr"
                        div("sudoku-grid") {
                            attributes["role"] = "grid"
                            attributes["aria-label"] = localized("ui.a11y.grid")
                            // Paused values are not in the page at all; the empty cells keep the board's shape
                            if (paused) { attributes["aria-hidden"] = "true"; attributes["inert"] = "" }
                            val highlighted = if (paused) emptySet() else getPrimaryHighlightCells(grid)
                            for (row in 0..8) {
                                div("sudoku-row") {
                                    attributes["role"] = "row"
                                    for (col in 0..8) {
                                        val index = row * 9 + col
                                        if (paused) div("cell")
                                        else renderCell(this@renderGameScreen, index, grid.getCell(index), index in highlighted, grid, boardHint, step)
                                    }
                                }
                            }
                        }
                        if (!paused && boardHint != null && boardHint.lines.isNotEmpty()) {
                            renderChainLinesSvg(this@renderGameScreen, boardHint, step)
                        }
                        if (paused) pauseOverlay(this@renderGameScreen)
                    }
                }

                div("play-panel") {
                    if (paused) attributes["inert"] = ""
                    actionLine(this@renderGameScreen)
                    controls(this@renderGameScreen, grid)
                    numberPad(this@renderGameScreen, grid)
                }

                if (showHints && !paused) {
                    if (stepped != null) renderSteppedHint(this@renderGameScreen, stepped, hints.size, sidebar)
                    else if (sidebar) renderHintSidebar(this@renderGameScreen, hints, selectedHint)
                    else renderHintCard(this@renderGameScreen, hints, selectedHint)
                }
            }
        }
    }
}

private fun FlowContent.gameHeader(app: SudokuApp, title: String, paused: Boolean) {
    val game = app.currentGame
    header("game-header") {
        div("nav-row") {
            iconButton("menu-btn", Icon.MENU, localized("ui.gameScreen.menu"), "menu") {
                app.prepareLeaveGameScreen()
                app.currentScreen = AppScreen.SETTINGS
                app.render()
            }
            div("header-brand") {
                h1 { +localized("ui.gameScreen.title") }
                if (game != null && title.isNotEmpty()) {
                    button(classes = "game-header-puzzle-title", type = ButtonType.button) {
                        attributes["data-key"] = "puzzle-title"
                        // Where there is no room for "Daily", the date alone still tells which puzzle this is
                        val cramped = window.innerWidth < 360 || (window.innerWidth < 700 && app.currentLayout().side)
                        val date = if (cramped) DailySchedule.dateOf(game.puzzleId) else null
                        if (date != null) attributes["aria-label"] = title
                        +(date?.let(::dayAndMonth) ?: title)
                        onClickFunction = {
                            app.puzzleInfoTarget = game
                            app.showPuzzleInfoModal = true
                            app.render()
                        }
                    }
                }
            }
            if (game != null && app.trackPlayTime && !app.isGameCompleted()) {
                val label = localized(if (paused) "ui.puzzleBrowser.resume" else "ui.buttonHelp.pauseBtn")
                iconButton("pause-btn", if (paused) Icon.PLAY else Icon.PAUSE, label, "pause") { app.togglePause() }
            }
            if (game != null) bookmarkButton(app, boardOf(game))
            iconButton("help-btn", Icon.HELP, localized("ui.settings.help"), "help") {
                app.showButtonHelpModal = true
                app.render()
            }
        }
        if (game != null) {
            div("game-info") {
                span("category ${game.category.name.lowercase()}") { +game.category.getLocalizedDisplayName() }
                stat("difficulty", Icon.STAR, localized("ui.buttonHelp.difficulty"), "${game.difficulty}")
                if (app.showTimer) stat("timer", Icon.CLOCK, localized("ui.buttonHelp.timer"), app.displayedPlayTime())
                stat("mistakes", Icon.MISTAKE, localized("ui.buttonHelp.mistakes"), "${game.mistakeCount}")
                stat("hints", Icon.HINT, localized("ui.buttonHelp.hintsUsed"), "${game.hintCount}")
            }
        }
    }
}

/** An icon with a figure. [name] is the class of the figure alone, so that the clock can be updated in place. */
private fun FlowContent.stat(name: String, icon: Icon, label: String, value: String) {
    span("stat-badge") {
        attributes["title"] = label
        icon(icon)
        span("visually-hidden") { +"$label: " }
        span(name) { +value }
    }
}

private fun FlowContent.iconButton(classes: String, icon: Icon, label: String, key: String, action: () -> Unit) {
    button(classes = "icon-btn $classes", type = ButtonType.button) {
        attributes["aria-label"] = label
        attributes["title"] = label
        attributes["data-key"] = key
        icon(icon)
        onClickFunction = { action() }
    }
}

/** The library or custom puzzle that is being played. For a daily challenge, the one it was taken from. */
internal fun boardOf(game: SavedGameState): String = game.boardId.ifEmpty { game.puzzleId }

/** A switch for the bookmark of a puzzle. Its name stays the same; whether it is on is told by its state and icon. */
internal fun FlowContent.bookmarkButton(app: SudokuApp, id: String, of: String = "", withText: Boolean = false) {
    val on = Bookmarks.contains(id)
    button(classes = "bookmark-btn ${if (withText) "action-btn" else "icon-btn"}${if (on) " on" else ""}", type = ButtonType.button) {
        attributes["aria-pressed"] = "$on"
        attributes["data-key"] = "bookmark-$id"
        val name = localized("ui.bookmarks.toggle")
        if (!withText) {
            attributes["aria-label"] = if (of.isEmpty()) name else "$name, $of"
            attributes["title"] = name
        }
        icon(if (on) Icon.BOOKMARKED else Icon.BOOKMARK)
        if (withText) +name
        onClickFunction = {
            Bookmarks.set(id, !Bookmarks.contains(id))
            // The entry leaves the list of bookmarks, and this button with it
            if (on && app.showBookmarked && app.currentScreen == AppScreen.PUZZLE_BROWSER && !app.hasOpenModal()) app.focusRequest = "bookmark-filter"
            app.render()
        }
    }
}

private fun FlowContent.pauseOverlay(app: SudokuApp) {
    div("pause-overlay") {
        onClickFunction = { app.resumeGame() }
        div("pause-message") {
            div("pause-text") { +localized("ui.gameScreen.paused") }
            // Its click reaches the overlay
            button(classes = "pause-resume", type = ButtonType.button) {
                attributes["data-key"] = "resume"
                icon(Icon.PLAY)
                +localized("ui.puzzleBrowser.resume")
            }
            div("pause-notification") { +localized("ui.gameScreen.pauseNotification") }
        }
    }
}

/** What a tap will do now, with the choices that change it. */
private fun FlowContent.actionLine(app: SudokuApp) {
    val action = app.nextAction()
    div("action-line") {
        p("action-text") { +action.text }
        if (app.selectedNumbers1.isNotEmpty()) {
            button(classes = "action-btn clear-btn", type = ButtonType.button) {
                attributes["data-key"] = "release"
                icon(Icon.CLOSE)
                +localized("ui.controls.release", "digits" to joinDigits(app.selectedNumbers1))
                onClickFunction = {
                    app.selectedNumbers1.clear()
                    app.render()
                }
            }
        }
        if (app.playMode == PlayMode.MULTI_SELECT_NOTES) {
            div("action-choice") {
                attributes["role"] = "group"
                attributes["aria-label"] = localized("ui.controls.multiAction")
                for ((choice, name, key) in listOf(
                    Triple(MultiSelectAction.CLEAR_SELECTED, "clr-sel-btn", "removeSelected"),
                    Triple(MultiSelectAction.CLEAR_OTHER, "clr-oth-btn", "removeOthers"))) {
                    val active = app.multiSelectAction == choice
                    button(classes = "action-btn $name${if (active) " active" else ""}", type = ButtonType.button) {
                        attributes["aria-pressed"] = "$active"
                        attributes["data-key"] = name
                        if (active) icon(Icon.CHECK)
                        +localized("ui.controls.$key")
                        onClickFunction = {
                            app.multiSelectAction = choice
                            app.render()
                        }
                    }
                }
            }
        }
    }
}

private fun FlowContent.controls(app: SudokuApp, grid: SudokuGrid) {
    val multi = app.playMode == PlayMode.MULTI_SELECT_NOTES
    div("controls") {
        attributes["role"] = "group"
        attributes["aria-label"] = localized("ui.buttonHelp.controls")
        tool("place-btn", Icon.PLACE, "ui.controls.place", localized("ui.controls.placeDesc"), pressed = !multi && !app.isNotesMode) {
            app.chooseEntryMode(EntryMode.PLACE)
        }
        tool("toggle-btn notes-btn", Icon.NOTES, "ui.controls.notes", localized("ui.buttonHelp.notesBtnDesc"), pressed = !multi && app.isNotesMode) {
            app.chooseEntryMode(if (app.isNotesMode) EntryMode.PLACE else EntryMode.NOTES)
        }
        tool("toggle-btn multi-notes-btn", Icon.MULTI, "ui.controls.multi", localized("ui.buttonHelp.notes2BtnDesc"), pressed = multi) {
            app.chooseEntryMode(if (multi) EntryMode.PLACE else EntryMode.MULTI)
        }
        tool("undo-btn", Icon.UNDO, "ui.controls.undo", localized("ui.buttonHelp.undoBtnDesc"), available = app.gameEngine.canUndo()) {
            app.handleUndo()
        }
        tool("erase-btn", Icon.ERASE, "ui.controls.erase", localized("ui.buttonHelp.eraseBtnDesc"), available = app.canErase(grid)) {
            app.handleErase(grid)
        }
        val manual = app.candidateMode == CandidateMode.MANUAL
        tool("hint-btn${if (app.isLoadingHints) " loading" else ""}", Icon.HINT, "ui.controls.hint",
            localized(if (manual) "ui.hintPanel.manualTitle" else if (app.isLoadingHints) "ui.hintPanel.searching" else "ui.buttonHelp.hintBtnDesc"),
            pressed = app.showHints, available = !manual && !app.isGameCompleted()) {
            app.toggleHints()
        }
    }
}

/**
 * A toolbar button. One that has nothing to do now is dimmed rather than disabled, so it keeps keyboard focus and
 * can say why. [pressed] is null for buttons that are not switches.
 */
private fun FlowContent.tool(classes: String, icon: Icon, labelKey: String, description: String,
                             pressed: Boolean? = null, available: Boolean = true, action: () -> Unit) {
    button(classes = "tool $classes${if (pressed == true) " active" else ""}${if (available) "" else " disabled"}", type = ButtonType.button) {
        attributes["title"] = description
        attributes["data-key"] = labelKey
        if (pressed != null) attributes["aria-pressed"] = "$pressed"
        if (!available) attributes["aria-disabled"] = "true"
        icon(icon)
        span("tool-label") { +localized(labelKey) }
        onClickFunction = { action() }
    }
}

private fun FlowContent.numberPad(app: SudokuApp, grid: SudokuGrid) {
    val placed = grid.cells.filter { it.isSolved }.groupingBy { it.value }.eachCount()
    div("number-pad") {
        attributes["role"] = "group"
        attributes["aria-label"] = localized("ui.buttonHelp.numberPads")
        attributes["dir"] = "ltr"
        for (num in 1..9) {
            val active = num in app.selectedNumbers1
            val done = (placed[num] ?: 0) >= 9
            button(classes = "num-btn${if (done) " completed" else if (active) " primary" else ""}", type = ButtonType.button) {
                attributes["data-key"] = "digit-$num"
                span("digit") { +"$num" }
                if (done) {
                    attributes["disabled"] = "true"
                    attributes["aria-label"] = localized("ui.a11y.digitDone", "digit" to num)
                    icon(Icon.CHECK)
                } else {
                    attributes["aria-pressed"] = "$active"
                    if (active) icon(if (app.playMode == PlayMode.MULTI_SELECT_NOTES) Icon.CHECK else Icon.LOCK)
                    onClickFunction = { app.handleNumberClick(num, grid) }
                }
            }
        }
    }
}

private fun FlowContent.renderCell(
    app: SudokuApp,
    cellIndex: Int,
    cell: SudokuCell,
    isPrimaryHighlight: Boolean,
    grid: SudokuGrid,
    selectedHint: TechniqueMatchInfo? = null,
    currentExplanationStep: ExplanationStepDto? = null
) {
    val row = cellIndex / 9
    val col = cellIndex % 9
    val isSelected = app.selectedCell == cellIndex

    // Visual mistake styling only when mistake detection is enabled
    val hasMistake = if (
        app.mistakeDetectionMode != MistakeDetectionMode.OFF &&
        cell.isSolved && !cell.isGiven && app.solution != null
    ) {
        val correctValue = app.solution!![cellIndex].digitToIntOrNull() ?: 0
        cell.value != correctValue
    } else false

    // Check if cell is highlighted by current explanation step
    val isStepHighlighted = currentExplanationStep?.highlightCells?.contains(cellIndex) == true

    // Check if cell is in a highlighted region from the current explanation step
    val isInHighlightedRegion = currentExplanationStep?.regions?.any { region ->
        when (region.type) {
            "row" -> row == region.index
            "column" -> col == region.index
            "box" -> {
                val boxRow = row / 3
                val boxCol = col / 3
                val boxIndex = boxRow * 3 + boxCol
                boxIndex == region.index
            }
            else -> false
        }
    } == true

    // Check if this cell has a coloured cell highlight from the explanation step
    val colouredCellType = currentExplanationStep?.colouredCells?.find { it.cellIndex == cellIndex }?.colourType

    // Build highlight class
    val highlightClass = when {
        isPrimaryHighlight -> " highlight-primary"
        else -> ""
    }

    // Hint highlighting - new system
    val isInCoverArea = selectedHint != null && cellIndex in selectedHint.highlightCells
    val isHintSolved = selectedHint?.solvedCells?.any { it.cell == cellIndex } == true

    // Get all digits that are being eliminated (across all eliminations)
    val allEliminationDigits = selectedHint?.eliminations?.map { it.digit }?.toSet() ?: emptySet()

    // Get elimination digits specifically for this cell
    val eliminationDigitsForThisCell = selectedHint?.eliminations
        ?.filter { cellIndex in it.cells }
        ?.map { it.digit }
        ?.toSet() ?: emptySet()

    // Get digits that match elimination digits but are NOT being eliminated from this cell
    // (i.e., in cover area, has the candidate, but not in elimination list for this cell)
    val matchingButNotEliminatedDigits = if (isInCoverArea) {
        allEliminationDigits.filter { digit ->
            digit in cell.displayCandidates && digit !in eliminationDigitsForThisCell
        }.toSet()
    } else emptySet()

    // Hint class for cell background (blue for cover area)
    val hintClass = when {
        colouredCellType == "warning" -> " hint-cell-warning"  // Warning highlight (yellow/orange)
        colouredCellType == "target" -> " hint-cell-target"    // Target highlight (green)
        colouredCellType == "primary" -> " hint-cell-primary"  // Primary highlight
        isStepHighlighted -> " hint-step-highlight"  // Current explanation step highlight
        isInHighlightedRegion -> " hint-region-highlight"  // Cell is in a highlighted region
        isHintSolved -> " hint-solved-cell"
        isInCoverArea -> " hint-cover-area"
        else -> ""
    }

    // Get solved digit for this cell from the hint
    val hintSolvedDigit = selectedHint?.solvedCells?.find { it.cell == cellIndex }?.digit

    // Check if ALL candidates in this cell are covered by selected numbers
    val allCandidatesCovered = !cell.isSolved && app.marksShown() &&
        cell.displayCandidates.isNotEmpty() &&
        app.selectedNumbers1.isNotEmpty() &&
        cell.displayCandidates.all { it in app.selectedNumbers1 }
    val coveredClass = if (allCandidatesCovered) " all-candidates-covered" else ""

    val solvedClass = if (cell.isSolved && !cell.isGiven) " solved" else ""
    val marks = if (!cell.isSolved && app.marksShown()) cell.displayCandidates.toSet() else emptySet()
    div("cell${if (isSelected) " selected" else ""}${if (cell.isGiven) " given" else ""}$solvedClass${if (hasMistake) " mistake" else ""}$highlightClass$hintClass$coveredClass") {
        attributes["role"] = "gridcell"
        attributes["tabindex"] = if (cellIndex == app.selectedCell ?: app.cursorCell) "0" else "-1"
        attributes["aria-selected"] = "$isSelected"
        attributes["aria-readonly"] = "${cell.isGiven}"
        attributes["aria-label"] = app.cellName(cell, marks, hasMistake)
        if (cell.isSolved) {
            span("cell-value") { +"${cell.value}" }
        } else if (marks.isNotEmpty()) {
            div("candidates") {
                attributes["aria-hidden"] = "true"  // They are in the cell's name
                for (n in 1..9) {
                    val inPrimary = n in app.selectedNumbers1
                    val pencilHighlightClass = if ((app.highlightMode == HighlightMode.PENCIL || app.showExplanation) && inPrimary) {
                        " pencil-highlight-primary"
                    } else ""

                    val pencilRemovalClass = when {
                        // Notes mode: slash on candidates that would be removed (selected and exist in cell)
                        app.playMode == PlayMode.PLACE && app.isNotesMode && inPrimary && n in cell.displayCandidates -> " pencil-removal"
                        // Multiselect CLEAR_SELECTED: slash on selected candidates that exist
                        app.playMode == PlayMode.MULTI_SELECT_NOTES && app.multiSelectAction == MultiSelectAction.CLEAR_SELECTED && inPrimary && n in cell.displayCandidates -> " pencil-removal"
                        // Multiselect CLEAR_OTHER: slash on non-selected candidates that exist (when selection is non-empty)
                        app.playMode == PlayMode.MULTI_SELECT_NOTES && app.multiSelectAction == MultiSelectAction.CLEAR_OTHER && app.selectedNumbers1.isNotEmpty() && !inPrimary && n in cell.displayCandidates -> " pencil-removal"
                        else -> ""
                    }

                    // Hint-specific pencil mark highlighting
                    val isElimination = n in eliminationDigitsForThisCell
                    val isMatchingButNotEliminated = n in matchingButNotEliminatedDigits
                    val isSolvedHint = n == hintSolvedDigit

                    // Check for coloured candidate from explanation step
                    val colouredCandidate = currentExplanationStep?.colouredCandidates?.find {
                        it.row == row && it.col == col && it.candidate == n
                    }
                    val colouredCandidateType = colouredCandidate?.colourType

                    val candidateClasses = buildString {
                        append("candidate")
                        if (n !in cell.displayCandidates) append(" hidden")
                        append(pencilHighlightClass)
                        append(pencilRemovalClass)
                        // coloured candidates from explanation step take priority
                        when (colouredCandidateType) {
                            "target" -> append(" hint-candidate-target")  // Green
                            "elimination" -> append(" hint-candidate-elimination")  // Red with strikethrough
                            "highlight" -> append(" hint-candidate-highlight")  // Yellow/amber
                            "info" -> append(" hint-candidate-info")  // Blue
                            else -> {
                                // Fall back to existing hint highlighting
                                if (isElimination) append(" hint-elimination")
                                if (isMatchingButNotEliminated) append(" hint-matching-not-eliminated")
                                if (isSolvedHint) append(" hint-solved")
                            }
                        }
                    }
                    span(candidateClasses) {
                        +"$n"
                    }
                }
            }
        }

        onClickFunction = {
            app.handleCellClick(cellIndex, grid)
        }
    }
}
