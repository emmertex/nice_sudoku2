import domain.SudokuCell
import i18n.LanguageConfig
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement

/** A localized string with its {{name}} placeholders filled in. */
internal fun localized(key: String, vararg values: Pair<String, Any>): String =
    values.fold(LanguageConfig.getString(key)) { result, (name, value) -> result.replace("{{$name}}", "$value") }

/** Elements beside #app, which renders replace: screen readers only follow a live region that stays in the page. */
internal fun persistentElement(id: String, setup: HTMLElement.() -> Unit): HTMLElement =
    (document.getElementById(id) ?: document.createElement("div").also {
        it.id = id
        (it as HTMLElement).setup()
        document.body!!.appendChild(it)
    }) as HTMLElement

/** Tell screen reader users about a change that focus does not already convey. */
internal fun announce(message: String) {
    val region = persistentElement("announcer") {
        className = "visually-hidden"
        setAttribute("role", "status")
        setAttribute("aria-live", "polite")
    }
    region.textContent = ""  // So that the same message twice is read twice
    window.setTimeout({ region.textContent = message }, 60)
}

internal fun joinDigits(digits: Iterable<Int>): String = digits.sorted().joinToString(", ")

/** What a screen reader says for a cell: position, given or editable, value, and the pencil marks on show. */
internal fun SudokuApp.cellName(cell: SudokuCell, marks: Set<Int>, mistake: Boolean): String {
    val value = cell.value.takeIf { cell.isSolved }
    return listOfNotNull(
        localized("ui.a11y.cell", "row" to cell.row + 1, "column" to cell.col + 1),
        when {
            value == null -> localized("ui.a11y.empty")
            cell.isGiven -> localized("ui.a11y.given", "digit" to value)
            else -> localized("ui.a11y.entered", "digit" to value)
        },
        if (mistake) localized("ui.a11y.mistake") else null,
        if (value == null && marks.isNotEmpty()) localized("ui.a11y.marks", "digits" to joinDigits(marks)) else null
    ).joinToString(", ")
}

/**
 * What the next tap will do, in one line. [mode] changes only when the way of entering numbers does, so moving
 * around the grid is not announced twice.
 */
internal data class NextAction(val text: String, val mode: String)

internal fun SudokuApp.nextAction(): NextAction {
    val digits = joinDigits(selectedNumbers1)
    val target = selectedCell?.let { gameEngine.getCurrentGrid().getCell(it) }?.takeIf { !it.isGiven && !it.isSolved }
    val multi = playMode == PlayMode.MULTI_SELECT_NOTES
    val key = when {
        isGameCompleted() -> "solved"
        multi && digits.isEmpty() -> "multiStart"
        multi -> if (multiSelectAction == MultiSelectAction.CLEAR_SELECTED) "multiRemove" else "multiKeep"
        digits.isNotEmpty() -> if (isNotesMode) "lockedNotes" else "lockedPlace"
        target != null -> if (isNotesMode) "cellNotes" else "cellPlace"
        else -> "start"
    }
    val modeName = localized(when { multi -> "ui.controls.multi"; isNotesMode -> "ui.controls.notes"; else -> "ui.controls.place" })
    return NextAction(localized("ui.action.$key", "digits" to digits), "$modeName/$digits/${if (multi) multiSelectAction.name else ""}")
}

/** Say what a move did, unless focus is in the grid: there the focused cell's new name is read anyway. */
internal fun SudokuApp.announceCell(index: Int) {
    val inGrid = document.activeElement?.classList?.contains("cell") == true
    if (inGrid && index == cursorCell) return
    val cell = gameEngine.getCurrentGrid().getCell(index)
    announce(cellName(cell, if (cell.isSolved) emptySet() else cell.displayCandidates.toSet(), mistake = false))
}

/** Announce a change in how numbers are entered. Called after each render of the game screen. */
internal fun SudokuApp.announceMode() {
    val action = nextAction()
    val before = announcedMode
    announcedMode = action.mode
    if (before != null && before != action.mode && currentGame != null) announce(action.text)
}
