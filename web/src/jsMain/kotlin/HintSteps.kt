import adapter.ColouredCandidateDto
import adapter.ColouredRegionDto
import adapter.ExplanationStepDto
import adapter.HintStatus
import adapter.TechniqueMatchInfo
import domain.SudokuGrid
import domain.learn.*
import domain.review.EventKind

/** How much of a hint is on show, when it is revealed step by step. */
internal enum class HintStage { AREA, TECHNIQUE, PATTERN, MOVE }

/**
 * A hint prepared for being revealed step by step. Only [HintStage.MOVE] names the move. The pattern is explained only
 * if it can be found on the board independently of the solver, and leads to the same move; otherwise that stage is
 * left out, because the solver does not say reliably which cells play which part.
 */
internal class SteppedHint(val hint: TechniqueMatchInfo, grid: SudokuGrid) {
    private val at = positionOf(grid)
    val entry: TechniqueEntry? = TechniqueCatalog.ofSolver(hint.techniqueName)
    val placements: List<Mark> = hint.solvedCells.map { Mark(it.cell, it.digit) }.distinct()
    /** Marks to remove. Those that merely follow from placing a digit are not listed: placing it removes them. */
    val removals: List<Mark> = if (placements.isNotEmpty()) emptyList()
        else hint.eliminations.flatMap { e -> e.cells.map { Mark(it, e.digit) } }.distinct().filter { at.has(it.cell, it.digit) }

    val pattern: Pattern? = entry?.takeIf { it.id in PatternFinder.supported && patternKey(it.id) != null }?.let { entry ->
        PatternFinder.find(entry.id, at).filter {
            if (placements.isNotEmpty()) it.placements.containsAll(placements) else removals.isNotEmpty() && it.eliminations.containsAll(removals)
        }.minByOrNull { it.effects.size }
    }

    val stages: List<HintStage> = HintStage.entries.filter { it != HintStage.PATTERN || pattern != null }

    /** The house to look at: one the pattern lies in, or the box with most of the cells involved. */
    val area: House? = pattern?.houses?.firstOrNull() ?: run {
        val cells = (hint.highlightCells + (placements + removals).map { it.cell }).distinct()
        House.boxes.maxByOrNull { box -> cells.count { it in box.cells } }?.takeIf { box -> cells.any { it in box.cells } }
    }

    val name: String get() = entry?.let { techniqueName(it.id) } ?: hint.techniqueName

    fun title(stage: HintStage): String = localized("ui.progressive.${stage.name.lowercase()}")

    fun text(stage: HintStage): String = when (stage) {
        HintStage.AREA -> area?.let { localized("ui.progressive.areaText", "house" to houseName(it)) } ?: localized("ui.progressive.wholeBoard")
        HintStage.TECHNIQUE -> listOfNotNull("$name.", entry?.let { techniqueSummary(it.id) } ?: localized("ui.progressive.notInGuide"),
            if (pattern == null) localized("ui.progressive.skipped") else null).joinToString(" ")
        HintStage.PATTERN -> patternText(pattern!!, at, guarded = true)
        HintStage.MOVE -> moveText(placements, removals)
    }

    private fun region(house: House) = ColouredRegionDto(house.type.name.lowercase(), house.index, "primary")
    private fun mark(mark: Mark, colour: String) = ColouredCandidateDto(mark.cell / 9, mark.cell % 9, mark.digit, colour)

    /** What the board marks at [stage]: nothing that the text of the stage does not say. */
    fun boardStep(stage: HintStage): ExplanationStepDto? {
        val found = pattern
        val shown = stage >= HintStage.PATTERN && found != null
        if (stage == HintStage.MOVE && !shown) return null  // The solver's own marks, see boardHint
        val moved = stage == HintStage.MOVE
        val single = found != null && found.placements.isNotEmpty()
        return ExplanationStepDto(
            stepNumber = stage.ordinal + 1, title = "", description = "",
            regions = (if (shown) found!!.houses else listOfNotNull(area)).map(::region),
            // A digit with one place left is not given away by marking that place
            highlightCells = if (shown && (moved || !single || found!!.technique == "naked-single")) found!!.cells else emptyList(),
            colouredCandidates = buildList {
                if (moved) {
                    placements.mapTo(this) { mark(it, "target") }
                    removals.mapTo(this) { mark(it, "elimination") }
                }
                if (shown && !single) for (cell in found!!.cells) for (digit in found.digits)
                    if (at.has(cell, digit) && Mark(cell, digit) !in removals) add(mark(Mark(cell, digit), "info"))
            }
        )
    }

    /** The solver's diagram, only with the move and only where [boardStep] has no better one. */
    fun boardHint(stage: HintStage): TechniqueMatchInfo? {
        if (stage != HintStage.MOVE || pattern != null) return null
        val changed = (placements + removals).map { it.cell }.toSet()
        return hint.copy(highlightCells = hint.highlightCells - changed)
    }
}

private fun positionOf(grid: SudokuGrid) =
    Position(grid.cells.map { it.value ?: 0 }, grid.cells.map { if (it.isSolved) emptySet() else it.displayCandidates.toSet() })

/** The selected hint for step-by-step display, or null if hints are shown in another way or there is none. */
internal fun SudokuApp.steppedHint(): SteppedHint? {
    if (!progressiveHints || !showHints) return null
    val hint = gameEngine.getHints().getOrNull(selectedHintIndex) ?: return null
    return preparedHint?.takeIf { it.hint === hint } ?: SteppedHint(hint, gameEngine.getCurrentGrid()).also { preparedHint = it }
}

internal fun SudokuApp.showHintStage(stage: HintStage) {
    val stepped = steppedHint() ?: return
    if (stage !in stepped.stages) return
    hintStage = stage
    render()
    announce(stepped.title(stage) + ". " + stepped.text(stage))
}

/** End a hint search in flight, because the player turned to something else. Hints that have arrived stay. */
internal fun SudokuApp.stopHintSearch() {
    if (gameEngine.interruptHintRequest()) isLoadingHints = false
}

/** Search again in the open panel. It counts as a new request only if the last one brought an answer. */
internal fun SudokuApp.searchHintsAgain() {
    if (!showHints || isLoadingHints || isPaused || hasOpenModal() || isGameCompleted()) return
    if (candidateMode == CandidateMode.MANUAL) return
    val counts = !gameEngine.hintStatus.undelivered
    closeHints()
    openHints(counts)
}

/** What went wrong with the last search, or null if nothing did. */
internal fun hintProblem(status: HintStatus): String? = when (status) {
    HintStatus.OFFLINE -> "offline"
    HintStatus.TIMEOUT -> "timeout"
    HintStatus.RATE_LIMITED -> "rateLimited"
    HintStatus.BUSY -> "busy"
    HintStatus.FAILED -> "failed"
    HintStatus.INTERRUPTED -> "interrupted"
    HintStatus.STALE -> "stale"
    HintStatus.IDLE, HintStatus.LOADING, HintStatus.READY, HintStatus.NONE -> null
}?.let { localized("ui.hintStatus.$it") }

/**
 * Make exactly the move that [stepped] has revealed, as one undoable step. Refused if the hint is not for the board as
 * it is now. The move counts like one made by hand; nothing else about it does.
 */
internal fun SudokuApp.applyHint(stepped: SteppedHint) {
    if (isPaused || hasOpenModal() || isGameCompleted() || currentGame == null) return
    if (hintStage != HintStage.MOVE || candidateMode != CandidateMode.AUTO) return
    val newer = newerSave()
    if (newer != null || steppedHint()?.hint !== stepped.hint) {
        if (newer != null) resumeGame(newer) else render()
        showToast(localized("ui.progressive.outdated"))
        return
    }
    val wrong = stepped.placements.count { checkMistake(it.cell, it.digit) } + stepped.removals.count { checkCandidateRemovalMistake(it.cell, it.digit, true) }
    val placesDigit = stepped.placements.isNotEmpty()
    if (!gameEngine.applyAsOneStep(stepped.placements.map { it.cell to it.digit }, stepped.removals.map { it.cell to it.digit })) return
    cursorCell = (stepped.placements + stepped.removals).first().cell
    closeHints()
    marksRevealed = true
    focusRequest = "cell"
    saveCurrentState(kind = EventKind.HINT_APPLIED)
    render()
    showToast(if (wrong == 0) localized("ui.progressive.applied") else localized(if (placesDigit) "ui.toasts.wrongNumber" else "ui.toasts.wrongCandidate"))
}
