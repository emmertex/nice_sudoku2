import domain.*
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction

private const val RECENT = 10

/** The rules behind the figures. Shown here and in Help, so that both say the same. */
internal fun FlowContent.countingRules() {
    ul { for (rule in 1..7) li { +localized("ui.progress.rule$rule") } }
}

internal fun SudokuApp.renderProgress() {
    val history = PlayHistory.load()
    val results = history.list
    appRoot.append {
        div("sudoku-container progress-screen") {
            attributes["data-screen"] = "progress"
            screenHeader("ui.progress.title", "ui.settings.back") { returnToGame() }

            if (!history.complete) p("progress-note") { attributes["role"] = "alert"; +localized("ui.progress.incomplete") }
            section("section") {
                h2 { +localized("ui.progress.total") }
                if (results.isEmpty()) p("progress-note") { +localized("ui.progress.empty") }
                else figures(this@renderProgress, summarize(results), times = false)
            }

            section("section") {
                div("mode-options sources") {
                    attributes["role"] = "group"
                    attributes["aria-label"] = localized("ui.progress.source")
                    for (source in ResultSource.entries) {
                        val active = source == progressSource
                        button(classes = "mode-btn${if (active) " active" else ""}", type = ButtonType.button) {
                            attributes["aria-pressed"] = "$active"
                            attributes["data-key"] = "source-${source.name.lowercase()}"
                            +localized("ui.progress.${source.name.lowercase()}")
                            onClickFunction = {
                                progressSource = source
                                render()
                            }
                        }
                    }
                }
                val chosen = results.filter { it.source == progressSource }
                if (progressSource == ResultSource.LIBRARY) libraryProgress(this@renderProgress, results)
                if (chosen.isEmpty()) p("progress-note") { +localized("ui.progress.emptySource") }
                else {
                    val groups = summarizeByCategory(chosen)
                    h3 { +localized("ui.progress.total") }
                    // Over several difficulties a best or average time would say little
                    figures(this@renderProgress, summarize(chosen), times = false)
                    h3 { +localized("ui.progress.byDifficulty") }
                    val most = groups.maxOf { it.second.completions }
                    for ((category, summary) in groups) div("difficulty-group") {
                        h4 { +categoryName(category) }
                        bar(summary.completions, most)
                        figures(this@renderProgress, summary, times = true)
                    }
                    recent(chosen)
                }
            }

            retainedReviews(this@renderProgress)

            section("section") {
                h2 { +localized("ui.progress.rulesTitle") }
                countingRules()
                h2 { +localized("ui.progress.storedTitle") }
                p("progress-note") { +localized("ui.progress.stored") }
                h2 { +localized("ui.learn.progressTitle") }
                p("progress-note") { +localized("ui.learn.progressNote") }
                button(classes = "clear-stats-btn", type = ButtonType.button) {
                    attributes["data-key"] = "clear-stats"
                    +localized("ui.progress.clear")
                    onClickFunction = { requestClearStatistics() }
                }
            }
        }
    }
}

private fun categoryName(category: DifficultyCategory): String =
    if (category == DifficultyCategory.CUSTOM) localized("ui.progress.ungraded") else category.getLocalizedDisplayName()

/** Label and figure pairs. Every best and average names the number of times behind it. */
private fun FlowContent.figures(app: SudokuApp, summary: ResultSummary, times: Boolean) {
    dl("figures") {
        fun figure(key: String, value: String, note: String? = null) = div {
            this@dl.dt { +localized(key) }
            this@dl.dd {
                +value
                if (note != null) span("figure-note") { +note }
            }
        }
        figure("ui.progress.puzzles", "${summary.puzzles}")
        figure("ui.progress.completions", "${summary.completions}")
        if (times) {
            val timed = localizedCount("ui.progress.timed", summary.timed)
            figure("ui.progress.best", summary.bestMs?.let(::writtenDuration) ?: "–", timed)
            figure("ui.progress.average", summary.averageMs?.let(::writtenDuration) ?: "–", timed)
        }
        figure("ui.progress.hints", "${summary.hintRequests}")
        figure("ui.progress.mistakes", "${summary.mistakes}",
            localized("ui.progress.checked", "checked" to summary.checked, "total" to summary.completions))
    }
}

/** A plain bar. The figures beside it say the same, so it is hidden from screen readers. */
internal fun FlowContent.bar(value: Int, of: Int) {
    div("bar") {
        attributes["aria-hidden"] = "true"
        div { attributes["style"] = "width: ${if (of == 0) 0 else value * 100 / of}%" }
    }
}

/** Solved and available puzzles of a bundled category, or null until the catalogue is there to count. */
internal fun catalogueProgress(category: DifficultyCategory, results: List<GameResult>, finished: Set<String>): Pair<Int, Int>? {
    val ids = PuzzleLibrary.puzzleCache[category]?.map { it.id }?.takeIf { it.isNotEmpty() } ?: return null
    return solvedInCatalogue(ids, results, finished) to ids.size
}

internal fun finishedSaves(): Set<String> = GameStateManager.loadAllGames().values.filter { it.isCompleted }.map { it.puzzleId }.toSet()

private fun FlowContent.libraryProgress(app: SudokuApp, results: List<GameResult>) {
    val finished = finishedSaves()
    h3 { +localized("ui.progress.libraryProgress") }
    ul("library-progress") {
        for (category in DifficultyCategory.entries) if (category != DifficultyCategory.CUSTOM) li {
            span { +category.getLocalizedDisplayName() }
            val progress = catalogueProgress(category, results, finished)
            span("library-count") {
                +(progress?.let { (solved, total) -> localized("ui.progress.solvedOf", "done" to solved, "total" to total) }
                    ?: localized(if (PuzzleLibrary.isPuzzlesLoaded(category)) "ui.progress.unavailable" else "ui.puzzleBrowser.loadingPuzzles"))
            }
            if (progress != null) bar(progress.first, progress.second)
            else if (!PuzzleLibrary.isPuzzlesLoaded(category)) app.redrawWhenLoaded(category, AppScreen.PROGRESS)
        }
    }
}

/** Draw [screen] again once [category] has arrived, if it is still on show. */
internal fun SudokuApp.redrawWhenLoaded(category: DifficultyCategory, screen: AppScreen) {
    if (!awaited.add(category to screen)) return
    PuzzleLibrary.getPuzzlesForCategoryAsync(category) {
        awaited.remove(category to screen)
        if (currentScreen == screen) render()
    }
}

private fun FlowContent.recent(results: List<GameResult>) {
    h3 { +localized("ui.progress.recent") }
    val listed = recentResults(results, RECENT)
    if (listed.isNotEmpty()) ol("recent") {
        for (result in listed) li {
            div("recent-head") {
                strong { +puzzleName(result) }
                span { +(result.completedOn?.let { CivilDate.parse(it) }?.let(::shortDate) ?: "") }
            }
            val mistakes = if (result.mistakes == 0 && !result.mistakesChecked) localized("ui.progress.notChecked") else "${result.mistakes}"
            div("recent-facts") {
                for ((key, value) in listOf(
                    "ui.modals.completion.difficulty" to categoryName(result.category),
                    "ui.modals.completion.time" to (result.timeMs?.let(::writtenDuration) ?: localized("ui.modals.completion.timeNotTracked")),
                    "ui.progress.hints" to "${result.hintRequests}",
                    "ui.progress.mistakes" to mistakes
                )) span { +"${localized(key)}: $value" }
            }
        }
    }
    if (results.any { it.completedAt == null }) p("progress-note") { +localized("ui.progress.undated") }
}

/** The name of the puzzle behind a result, also when an import has been deleted since. */
private fun puzzleName(result: GameResult): String = puzzleName(result.dailyDate, result.source, result.boardId, result.category)

/** [title] is what is known of the title if neither a save nor an import has one. */
internal fun puzzleName(dailyDate: String?, source: ResultSource, boardId: String, category: DifficultyCategory, title: String = ""): String {
    dailyDate?.let { CivilDate.parse(it) }?.let { return localized("ui.daily.gameTitle", "date" to shortDate(it)) }
    if (source == ResultSource.CUSTOM) {
        return GameStateManager.loadGame(boardId)?.title?.ifBlank { null }
            ?: GameStateManager.loadCustomPuzzles().find { it.id == boardId }?.title?.ifBlank { null }
            ?: title.ifBlank { localized("ui.progress.custom") }
    }
    return "${categoryName(category)} #${boardId.substringAfterLast('_')}"
}

private fun SudokuApp.requestClearStatistics() {
    confirmRequest = ConfirmRequest(localized("ui.progress.clearTitle"), localized("ui.progress.clearMessage"), localized("ui.progress.clear")) {
        val cleared = PlayHistory.clear()
        render()
        if (cleared) showToast(localized("ui.progress.cleared"))
    }
    render()
}
