import domain.DifficultyCategory
import domain.SavedGameState
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import org.w3c.dom.Element
import view.Icon
import view.icon

/** The preferences a play style sets. Everything else, such as theme and time tracking, is left as it is. */
internal data class PlayStyle(
    val candidateMode: CandidateMode,
    val mistakes: MistakeDetectionMode,
    val showTimer: Boolean,
    val marks: MarksDisplay,
    val highlight: HighlightMode,
    val keepNumber: Boolean,
    val guidedHints: Boolean
)

internal enum class Preset(val style: PlayStyle) {
    RELAXED(PlayStyle(CandidateMode.AUTO, MistakeDetectionMode.PLACEMENT, showTimer = false,
        MarksDisplay.WHEN_NEEDED, HighlightMode.PLACED, keepNumber = false, guidedHints = false)),
    CLASSIC(PlayStyle(CandidateMode.MANUAL, MistakeDetectionMode.PLACEMENT, showTimer = true,
        MarksDisplay.ALWAYS, HighlightMode.PENCIL, keepNumber = false, guidedHints = false)),
    TRAINING(PlayStyle(CandidateMode.AUTO, MistakeDetectionMode.CANDIDATE, showTimer = true,
        MarksDisplay.ALWAYS, HighlightMode.PENCIL, keepNumber = false, guidedHints = true));

    val key = name.lowercase()
}

internal fun SudokuApp.currentStyle() = PlayStyle(
    candidateMode, mistakeDetectionMode, showTimer, marksDisplay, highlightMode, keepNumberSelected, guidedHints)

/** One preference a style would change. All three are localized. */
internal data class StyleChange(val setting: String, val from: String, val to: String)

internal fun styleChanges(from: PlayStyle, to: PlayStyle): List<StyleChange> {
    fun <T> change(setting: String, pick: (PlayStyle) -> T, name: (T) -> String): StyleChange? =
        if (pick(from) == pick(to)) null else StyleChange(localized(setting), localized(name(pick(from))), localized(name(pick(to))))
    return listOfNotNull(
        change("ui.settings.candidateMode", { it.candidateMode }) {
            if (it == CandidateMode.AUTO) "ui.settings.auto" else "ui.settings.manual"
        },
        change("ui.settings.mistakeDetection", { it.mistakes }) {
            when (it) {
                MistakeDetectionMode.OFF -> "ui.settings.off"
                MistakeDetectionMode.PLACEMENT -> "ui.settings.placement"
                MistakeDetectionMode.CANDIDATE -> "ui.settings.candidate"
            }
        },
        change("ui.settings.clock", { it.showTimer }) { if (it) "ui.settings.shown" else "ui.settings.hidden" },
        change("ui.settings.marks", { it.marks }) {
            if (it == MarksDisplay.ALWAYS) "ui.settings.marksAlways" else "ui.settings.marksNeeded"
        },
        change("ui.settings.highlightMode", { it.highlight }) {
            when (it) {
                HighlightMode.PLACED -> "ui.modes.placed"
                HighlightMode.RCB_SELECTED -> "ui.modes.rcbSel"
                HighlightMode.RCB_ALL -> "ui.modes.rcbAll"
                HighlightMode.PENCIL -> "ui.modes.pencil"
            }
        },
        change("ui.settings.numberEntry", { it.keepNumber }) { if (it) "ui.settings.numberEntryKeep" else "ui.settings.numberEntryOnce" },
        change("ui.settings.hintDetail", { it.guidedHints }) { if (it) "ui.settings.hintGuided" else "ui.settings.hintList" }
    )
}

/** Show the play styles. On the first run no game exists yet, so no clock runs behind the dialog. */
internal fun SudokuApp.offerPresets() {
    showPresets = true
    chosenPreset = null
    render()
}

/** Skip on the first run, Cancel from Settings. Neither changes a preference. */
internal fun SudokuApp.dismissPresets() {
    showPresets = false
    if (firstRun) {
        firstRun = false
        GameStateManager.setPreset("SKIPPED")
        startDefaultGame()
    }
    render()
}

/** Apply [preset], asking first if that would change pencil marks on the board. */
internal fun SudokuApp.requestPreset(preset: Preset) {
    if (preset.style.candidateMode != candidateMode && hasMarksToLose()) {
        confirmRequest = ConfirmRequest(localized("ui.presets.marksTitle"), localized("ui.presets.marksMessage"), localized("ui.presets.marksConfirm")) {
            applyPreset(preset)
        }
        render()
    } else {
        applyPreset(preset)
    }
}

/** Whether switching candidate mode would undo work on the open puzzle. Digits are kept either way. */
private fun SudokuApp.hasMarksToLose(): Boolean {
    val game = currentGame ?: return false
    if (game.isCompleted) return false
    return gameEngine.canUndo() ||
        SavedGameState.createStateString(gameEngine.getCurrentGrid()) != GameStateManager.initialCurrentStateString(game.puzzleString)
}

private fun SudokuApp.applyPreset(preset: Preset) {
    val style = preset.style
    if (style.candidateMode != candidateMode && !applyCandidateMode(style.candidateMode)) return
    mistakeDetectionMode = style.mistakes
    GameStateManager.setMistakeDetectionMode(style.mistakes)
    showTimer = style.showTimer
    GameStateManager.setShowTimer(style.showTimer)
    marksDisplay = style.marks
    GameStateManager.setMarksDisplay(style.marks)
    highlightMode = style.highlight
    GameStateManager.setHighlightMode(style.highlight)
    keepNumberSelected = style.keepNumber
    GameStateManager.setKeepNumberSelected(style.keepNumber)
    guidedHints = style.guidedHints
    GameStateManager.setGuidedHints(style.guidedHints)
    GameStateManager.setPreset(preset.name)

    showPresets = false
    if (firstRun) {
        firstRun = false
        startDefaultGame(category = if (preset == Preset.RELAXED) DifficultyCategory.BEGINNER else DifficultyCategory.EASY)
        render()
    } else {
        render()
        showToast(localized("ui.presets.applied", "name" to localized("ui.presets.${preset.key}")))
    }
}

internal fun SudokuApp.renderPresetModal() {
    val chosen = chosenPreset
    appRoot.append {
        div("modal-overlay") {
            // On the first run a stray tap beside the dialog must not make the choice
            onClickFunction = { event ->
                if (!firstRun && (event.target as? Element)?.classList?.contains("modal-overlay") == true) dismissPresets()
            }
            div("modal-content preset-modal") {
                h1 { +localized(if (firstRun) "ui.presets.welcome" else "ui.presets.title") }
                p("preset-intro") { +localized("ui.presets.intro") }
                div("preset-list") {
                    for (preset in Preset.entries) {
                        val active = preset == chosen
                        div("preset-card${if (active) " active" else ""}") {
                            button(classes = "preset-btn", type = ButtonType.button) {
                                attributes["aria-expanded"] = "$active"
                                attributes["data-key"] = "preset-${preset.key}"
                                span("preset-name") {
                                    +localized("ui.presets.${preset.key}")
                                    if (active) icon(Icon.CHECK)
                                }
                                span("preset-desc") { +localized("ui.presets.${preset.key}Desc") }
                                onClickFunction = {
                                    chosenPreset = preset
                                    render()
                                }
                            }
                            if (active) presetDetails(this@renderPresetModal, preset)
                        }
                    }
                }
                div("completion-actions") {
                    button(classes = "close-btn", type = ButtonType.button) {
                        attributes["data-key"] = "preset-skip"
                        +localized(if (firstRun) "ui.presets.skip" else "ui.modals.restart.cancel")
                        onClickFunction = { dismissPresets() }
                    }
                    if (chosen != null) {
                        button(classes = "next-btn", type = ButtonType.button) {
                            attributes["data-key"] = "preset-apply"
                            +localized(if (firstRun) "ui.presets.start" else "ui.presets.apply", "name" to localized("ui.presets.${chosen.key}"))
                            onClickFunction = { requestPreset(chosen) }
                        }
                    }
                }
                if (firstRun) p("preset-later") { +localized("ui.presets.later") }
            }
        }
    }
}

private fun FlowContent.presetDetails(app: SudokuApp, preset: Preset) {
    val changes = styleChanges(app.currentStyle(), preset.style)
    div("preset-details") {
        h2 { +localized("ui.presets.changes") }
        if (changes.isEmpty() && !(app.firstRun && preset == Preset.RELAXED)) p { +localized("ui.presets.noChanges") }
        else ul {
            if (app.firstRun && preset == Preset.RELAXED) li { +localized("ui.presets.beginner") }
            for (change in changes) li {
                +"${change.setting}: "
                del { +change.from }
                span("visually-hidden") { +" ${localized("ui.presets.becomes")} " }
                span("change-arrow") { attributes["aria-hidden"] = "true"; +" → " }
                strong { +change.to }
            }
        }
        p("preset-note") { +localized("ui.presets.${preset.key}Note") }
        if (!app.firstRun && app.currentGame != null) p("preset-note") { +localized("ui.presets.keeps") }
    }
}
