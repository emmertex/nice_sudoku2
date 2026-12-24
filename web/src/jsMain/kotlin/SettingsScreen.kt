import domain.*
import i18n.LanguageConfig
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import view.Theme
import view.applyTheme

/** One choice within a setting. The key names its label, and with "Desc" added, its explanation. */
private class Choice<T>(val value: T, val labelKey: String, val descKey: String = "${labelKey}Desc")

/** A setting with a few choices, of which one is always active. */
private fun <T> FlowContent.setting(titleKey: String, current: T, choices: List<Choice<T>>, classes: String = "", choose: (T) -> Unit) {
    section("section") {
        h2 { +localized(titleKey) }
        p("setting-desc") { +localized("${titleKey}Desc") }
        div("mode-options $classes") {
            attributes["role"] = "group"
            attributes["aria-label"] = localized(titleKey)
            for (choice in choices) {
                val active = choice.value == current
                button(classes = "mode-btn${if (active) " active" else ""}", type = ButtonType.button) {
                    attributes["aria-pressed"] = "$active"
                    attributes["data-key"] = choice.labelKey
                    +localized(choice.labelKey)
                    onClickFunction = { if (!active) choose(choice.value) }
                }
            }
        }
        div("mode-explanation") { +localized(choices.first { it.value == current }.descKey) }
    }
}

/**
 * Extension function for rendering the Settings screen in SudokuApp.
 */
internal fun SudokuApp.renderSettings() {
    appRoot.append {
        div("sudoku-container settings") {
            attributes["data-screen"] = "settings"
            screenHeader("ui.settings.title", "ui.settings.back") { returnToGame() }

            dailyCard(this@renderSettings, today())

            section("section") {
                h2 { +localized("ui.settings.navigation") }
                div("nav-grid") {
                    fun entry(key: String, open: () -> Unit) = button(classes = "settings-nav-btn", type = ButtonType.button) {
                        attributes["data-key"] = key
                        +localized(key)
                        onClickFunction = { open(); render() }
                    }
                    entry("ui.settings.puzzles") { currentScreen = AppScreen.PUZZLE_BROWSER }
                    entry("ui.learn.title") { openLearn() }
                    entry("ui.progress.title") { currentScreen = AppScreen.PROGRESS }
                    entry("ui.settings.importExport") { currentScreen = AppScreen.IMPORT_EXPORT }
                    entry("ui.presets.title") { offerPresets() }
                    entry("ui.modals.version.title") { showVersionModal = true }
                    entry("ui.settings.about") { showAboutModal = true }
                    entry("ui.settings.help") { showHelpModal = true }
                }
            }

            setting("ui.settings.highlightMode", highlightMode, listOf(
                Choice(HighlightMode.PENCIL, "ui.modes.pencil", "ui.modes.pencilDescription"),
                Choice(HighlightMode.RCB_ALL, "ui.modes.rcbAll", "ui.modes.rcbAllDescription"),
                Choice(HighlightMode.RCB_SELECTED, "ui.modes.rcbSel", "ui.modes.rcbSelectedDescription"),
                Choice(HighlightMode.PLACED, "ui.modes.placed", "ui.modes.placedDescription")
            )) {
                highlightMode = it
                GameStateManager.setHighlightMode(it)
                render()
            }

            setting("ui.settings.theme", currentTheme, listOf(
                Choice(Theme.DARK, "ui.settings.dark"), Choice(Theme.BLUE, "ui.settings.blue"),
                Choice(Theme.LIGHT, "ui.settings.light"), Choice(Theme.EPAPER, "ui.settings.ePaper")
            ), "theme-options") {
                currentTheme = it
                GameStateManager.setTheme(it)
                applyTheme(it)
                render()
            }

            setting("ui.settings.candidateMode", candidateMode, listOf(
                Choice(CandidateMode.AUTO, "ui.settings.auto"), Choice(CandidateMode.MANUAL, "ui.settings.manual")
            )) {
                requestCandidateMode(it, localized("ui.settings.candidateMode"),
                    localized(if (it == CandidateMode.AUTO) "ui.settings.autoConfirm" else "ui.settings.manualConfirm"))
            }

            setting("ui.settings.marks", marksDisplay, listOf(
                Choice(MarksDisplay.ALWAYS, "ui.settings.marksAlways"), Choice(MarksDisplay.WHEN_NEEDED, "ui.settings.marksNeeded")
            )) {
                marksDisplay = it
                GameStateManager.setMarksDisplay(it)
                render()
            }

            setting("ui.settings.numberEntry", keepNumberSelected, listOf(
                Choice(false, "ui.settings.numberEntryOnce"), Choice(true, "ui.settings.numberEntryKeep")
            )) {
                keepNumberSelected = it
                GameStateManager.setKeepNumberSelected(it)
                render()
            }

            setting("ui.settings.hintPlacement", hintPlacement, listOf(
                Choice(HintPlacement.AUTO, "ui.settings.hintPlacementAuto"),
                Choice(HintPlacement.SIDEBAR, "ui.settings.hintPlacementSide"),
                Choice(HintPlacement.BELOW, "ui.settings.hintPlacementBelow")
            )) {
                hintPlacement = it
                GameStateManager.setHintPlacement(it)
                render()
            }

            setting("ui.settings.hintDetail", guidedHints, listOf(
                Choice(false, "ui.settings.hintList"), Choice(true, "ui.settings.hintGuided")
            )) {
                guidedHints = it
                GameStateManager.setGuidedHints(it)
                render()
            }

            setting("ui.progressive.setting", progressiveHints, listOf(
                Choice(false, "ui.progressive.off"), Choice(true, "ui.progressive.on")
            )) {
                progressiveHints = it
                GameStateManager.setProgressiveHints(it)
                closeHints()  // An explanation that is already open would otherwise start over at another point
                render()
            }

            setting("ui.settings.mistakeDetection", mistakeDetectionMode, listOf(
                Choice(MistakeDetectionMode.OFF, "ui.settings.off"),
                Choice(MistakeDetectionMode.PLACEMENT, "ui.settings.placement"),
                Choice(MistakeDetectionMode.CANDIDATE, "ui.settings.candidate")
            )) {
                mistakeDetectionMode = it
                GameStateManager.setMistakeDetectionMode(it)
                render()
            }

            setting("ui.settings.clock", showTimer, listOf(
                Choice(true, "ui.settings.shown"), Choice(false, "ui.settings.hidden")
            )) {
                showTimer = it
                GameStateManager.setShowTimer(it)
                render()
            }

            setting("ui.settings.trackPlayTime", trackPlayTime, listOf(
                Choice(true, "ui.settings.trackPlayTimeOn"), Choice(false, "ui.settings.trackPlayTimeOff")
            )) {
                if (it) {
                    // Leaving the game pauses it, so the clock must not run in this menu either
                    isPaused = currentGame != null && !isGameCompleted()
                } else {
                    saveCurrentState(passive = true)
                    segmentStart = null
                    isPaused = false
                }
                trackPlayTime = it
                GameStateManager.setTrackPlayTime(it)
                render()
            }

            setting("ui.replay.setting", ReviewStore.enabled(), listOf(Choice(true, "ui.replay.on"), Choice(false, "ui.replay.off"))) {
                ReviewStore.setEnabled(it)
                render()
            }

            section("section") {
                h2 { +localized("ui.settings.language") }
                p("setting-desc") { +localized("ui.settings.languageDesc") }
                div("mode-options language-options") {
                    for (lang in LanguageConfig.getAvailableLanguages()) {
                        val active = LanguageConfig.currentLanguage == lang.code
                        button(classes = "mode-btn${if (active) " active" else ""}", type = ButtonType.button) {
                            attributes["aria-pressed"] = "$active"
                            attributes["data-key"] = "language-${lang.code}"
                            attributes["lang"] = lang.code
                            +lang.name
                            onClickFunction = {
                                if (!active) {
                                    setLanguageWithUrl(lang.code)
                                    render()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The top of every screen but the game: a way back, and the heading that takes focus when the screen opens. */
internal fun FlowContent.screenHeader(titleKey: String, backKey: String, back: () -> Unit) =
    header(localized(titleKey), localized(backKey), null, back)

/** The same for a [title] that is already localized. [key] lets focus be sent to the heading. */
internal fun FlowContent.titledHeader(title: String, key: String?, back: () -> Unit) = header(title, localized("ui.settings.back"), key, back)

private fun FlowContent.header(title: String, backLabel: String, key: String?, back: () -> Unit) {
    header("header") {
        button(classes = "back-btn", type = ButtonType.button) {
            attributes["data-key"] = "back"
            +backLabel
            onClickFunction = { back() }
        }
        h1 {
            attributes["tabindex"] = "-1"
            if (key != null) attributes["data-key"] = key
            +title
        }
    }
}
