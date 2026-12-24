import kotlinx.browser.document
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import kotlinx.html.js.onInputFunction
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import domain.*
import domain.getLocalizedDisplayName
import i18n.LanguageConfig

/**
 * Extension function for rendering the Puzzle Browser screen in SudokuApp.
 */
internal fun SudokuApp.renderPuzzleBrowser() {
    val summaries = GameStateManager.getGameSummaries()
    val incompleteSummaries = summaries.filter { !it.isCompleted }
    
    appRoot.append {
        div("sudoku-container browser") {
            attributes["data-screen"] = "browser"
            screenHeader("ui.puzzleBrowser.title", "ui.puzzleBrowser.back") { returnToGame() }
            
            dailyCard(this@renderPuzzleBrowser, today())

            // Resume incomplete games
            if (incompleteSummaries.isNotEmpty()) {
                div("section") {
                    h2 { +LanguageConfig.getString("ui.puzzleBrowser.resumeGame") }
                    div("game-list") {
                        for (summary in incompleteSummaries) {
                            // Use stored category, fallback to difficulty-based for edge cases
                            val displayCategory = summary.category
                            div("game-item") {
                                // Show title if available
                                if (summary.title.isNotEmpty()) {
                                    button(classes = "game-title", type = ButtonType.button) {
                                        +summary.title
                                        attributes["title"] = LanguageConfig.getString("ui.puzzleBrowser.puzzleInfo")
                                        onClickFunction = {
                                            GameStateManager.loadGame(summary.puzzleId)?.let {
                                                puzzleInfoTarget = it
                                                showPuzzleInfoModal = true
                                                render()
                                            }
                                        }
                                    }
                                }
                                span("category ${displayCategory.name.lowercase()}") { 
                                    +displayCategory.getLocalizedDisplayName()
                                }
                                span("progress") { +"${summary.progressPercent}%" }
                                span("time") { +formatTime(summary.elapsedTimeMs) }
                                span("mistakes") { +"❌${summary.mistakeCount}" }
                                span("hints") { +"💡${summary.hintCount}" }
                                button(classes = "resume-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.resume")
                                    onClickFunction = {
                                val saved = GameStateManager.loadGame(summary.puzzleId)
                                if (saved != null) {
                                    resumeGame(saved)
                                }
                                    }
                                }
                                button(classes = "delete-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.delete")
                                    attributes["aria-label"] = LanguageConfig.getString("ui.puzzleBrowser.deleteTitle")
                                    attributes["title"] = attributes.getValue("aria-label")
                                    onClickFunction = {
                                        requestDelete(summary.puzzleId, summary.title, custom = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            
            // Category selector
            div("section") {
                h2 { +LanguageConfig.getString("ui.puzzleBrowser.newPuzzle") }
                div("category-header") {
                    div("category-tabs") {
                        for (cat in DifficultyCategory.entries) {
                            val active = !showBookmarked && selectedCategory == cat
                            button(classes = "tab-btn ${if (active) "active" else ""}") {
                                attributes["aria-pressed"] = "$active"
                                attributes["data-key"] = "category-${cat.name}"
                                +cat.getLocalizedDisplayName()
                                onClickFunction = {
                                    selectedCategory = cat
                                    showBookmarked = false
                                    browserSelectedPuzzleId = null
                                    render()
                                }
                            }
                        }
                    }
                    // Hide completed toggle
                    label(classes = "toggle-label") {
                        input(InputType.checkBox, classes = "toggle-checkbox") {
                            attributes["data-key"] = "bookmark-filter"
                            checked = showBookmarked
                            onInputFunction = {
                                showBookmarked = !showBookmarked
                                browserSelectedPuzzleId = null
                                render()
                            }
                        }
                        span { +localized("ui.bookmarks.filter") }
                    }
                    // Bookmarks are listed whether completed or not
                    if (!showBookmarked) label(classes = "toggle-label") {
                        input(InputType.checkBox, classes = "toggle-checkbox") {
                            attributes["data-key"] = "hide-completed"
                            checked = hideCompletedPuzzles
                            onInputFunction = {
                                hideCompletedPuzzles = !hideCompletedPuzzles
                                GameStateManager.setHideCompleted(hideCompletedPuzzles)
                                render()
                            }
                        }
                        span { +LanguageConfig.getString("ui.puzzleBrowser.hideCompleted") }
                    }
                }
                
                val wanted = if (showBookmarked) DifficultyCategory.entries else listOf(selectedCategory)
                val bookmarks = if (showBookmarked) Bookmarks.all() else emptySet()
                val puzzles = wanted.flatMap { PuzzleLibrary.getPuzzlesForCategory(it) }.filter { !showBookmarked || it.id in bookmarks }
                val loading = wanted.filter { PuzzleLibrary.isPuzzlesLoading(it) }
                val isLoading = loading.isNotEmpty()
                loading.forEach { redrawWhenLoaded(it, AppScreen.PUZZLE_BROWSER) }

                if (!showBookmarked && selectedCategory != DifficultyCategory.CUSTOM) categoryProgress(this@renderPuzzleBrowser, puzzles)

                // Puzzle list
                div("puzzle-list") {
                    if (isLoading) {
                        div("empty-message") {
                            +LanguageConfig.getString("ui.puzzleBrowser.loadingPuzzles")
                        }
                    } else if (showBookmarked && bookmarks.isEmpty()) {
                        div("empty-message") { +localized("ui.bookmarks.empty") }
                    } else if (showBookmarked) {
                        // Puzzles that an update or a deletion has removed. Their games, if any, can still be opened
                        for (id in (bookmarks - puzzles.map { it.id }.toSet()).sorted()) missingBookmark(this@renderPuzzleBrowser, id)
                    } else if (puzzles.isEmpty() && selectedCategory == DifficultyCategory.CUSTOM) {
                        div("empty-message") {
                            +LanguageConfig.getString("ui.puzzleBrowser.noCustomPuzzles")
                        }
                    } else if (puzzles.isEmpty()) {
                        div("empty-message") {
                            +LanguageConfig.getString("ui.puzzleBrowser.noPuzzlesAvailable")
                        }
                    }
                    for ((position, puzzle) in puzzles.withIndex()) {
                        val custom = puzzle.id.startsWith("custom_")
                        val index = if (showBookmarked) PuzzleLibrary.getPuzzlesForCategory(
                            if (custom) DifficultyCategory.CUSTOM else puzzle.category).indexOfFirst { it.id == puzzle.id } else position
                        val existingGame = summaries.find { it.puzzleId == puzzle.id }
                        val isCompleted = existingGame?.isCompleted == true
                        
                        // Skip completed puzzles if hide completed is enabled
                        if (hideCompletedPuzzles && isCompleted && !showBookmarked) continue
                        
                        val puzzleTitleDisplay = if (custom) {
                            puzzle.title.ifBlank { existingGame?.title.orEmpty() }
                        } else {
                            puzzle.title
                        }
                        div("puzzle-item ${if (isCompleted) "completed" else ""} ${if (puzzle.id == browserSelectedPuzzleId) "puzzle-item-selected" else ""}") {
                            button(classes = "puzzle-num puzzle-num-select", type = ButtonType.button) {
                                +"#${index + 1}"
                                attributes["aria-label"] = "#${index + 1}, ${localized("ui.puzzleBrowser.puzzleDetails")}"
                                attributes["aria-pressed"] = "${puzzle.id == browserSelectedPuzzleId}"
                                attributes["data-key"] = "details-${puzzle.id}"
                                onClickFunction = {
                                    browserSelectedPuzzleId =
                                        if (browserSelectedPuzzleId == puzzle.id) null else puzzle.id
                                    render()
                                }
                            }
                            val puzzleUrl = puzzle.url
                            if (puzzleTitleDisplay.isNotEmpty()) {
                                if (puzzleUrl.isNotEmpty()) {
                                    a(href = puzzleUrl, target = "_blank", classes = "puzzle-title-link") {
                                        +puzzleTitleDisplay
                                    }
                                } else {
                                    span("puzzle-title") { +puzzleTitleDisplay }
                                }
                            }
                            // Show category for graded custom puzzles
                            if (custom && puzzle.difficulty > 0) {
                                val displayCategory = DifficultyCategory.fromDifficulty(puzzle.difficulty)
                                span("category ${displayCategory.name.lowercase()}") { 
                                    +displayCategory.getLocalizedDisplayName()
                                }
                            }
                            if (puzzle.difficulty > 0) {
                                span("difficulty") { +"★ ${puzzle.difficulty}" }
                            }
                            if (existingGame != null) {
                                if (isCompleted) {
                                    span("status completed") { +LanguageConfig.getString("ui.puzzleBrowser.completed") }
                                    span("completion-stats") { 
                                        +"${recordedTime(existingGame.elapsedTimeMs, true, existingGame.timeUntracked)} · ❌${existingGame.mistakeCount} · 💡${existingGame.hintCount}"
                                    }
                                } else {
                                    span("status progress") { +"${existingGame.progressPercent}%" }
                                }
                            }
                            button(classes = "info-btn") {
                                +"ℹ️"
                                attributes["aria-label"] = "${LanguageConfig.getString("ui.puzzleBrowser.puzzleInfo")}, #${index + 1}"
                                attributes["title"] = LanguageConfig.getString("ui.puzzleBrowser.puzzleInfo")
                                onClickFunction = {
                                    puzzleInfoTarget = puzzle
                                    showPuzzleInfoModal = true
                                    render()
                                }
                            }
                            bookmarkButton(this@renderPuzzleBrowser, puzzle.id, of = puzzleTitleDisplay.ifEmpty { "#${index + 1}" })
                            // Show delete button for custom puzzles
                            if (custom) {
                                button(classes = "delete-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.delete")
                                    attributes["aria-label"] = LanguageConfig.getString("ui.puzzleBrowser.deleteCustomPuzzle")
                                    attributes["title"] = attributes.getValue("aria-label")
                                    onClickFunction = {
                                        requestDelete(puzzle.id, puzzle.title, custom = true)
                                    }
                                }
                            }
                            if (isCompleted) {
                                button(classes = "resume-btn view-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.view")
                                    onClickFunction = { startNewGame(puzzle) }
                                }
                                button(classes = "play-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.replay")
                                    onClickFunction = { requestRestart(puzzle.id, openAfter = true) }
                                }
                            } else {
                                button(classes = "play-btn") {
                                    +LanguageConfig.getString(
                                        if (existingGame != null) "ui.puzzleBrowser.resume" else "ui.puzzleBrowser.play")
                                    onClickFunction = { startNewGame(puzzle) }
                                }
                            }
                        }
                    }
                }

                browserSelectedPuzzleId?.let { selId ->
                    puzzles.find { it.id == selId }?.let { sp ->
                        val saved = GameStateManager.loadGame(selId)
                        val customPuzzle = GameStateManager.loadCustomPuzzles().find { it.id == selId }
                        val locks = saved?.metadataImportLocks ?: sp.metadataImportLocks
                        fun eff(savedStr: String?, puzzleStr: String) =
                            savedStr?.takeIf { it.isNotBlank() } ?: puzzleStr
                        val titleEff = eff(saved?.title, sp.title)
                        val authorEff = eff(saved?.author, sp.author)
                        val contactEff = eff(saved?.authorContact, sp.authorContact)
                        val descEff = eff(saved?.description, sp.description)
                        val canSaveMetadata = (customPuzzle != null || saved != null) &&
                            !(locks.title && locks.author && locks.authorContact && locks.description)

                        div("puzzle-details-section") {
                            h2 { +LanguageConfig.getString("ui.puzzleBrowser.puzzleDetails") }
                            button(classes = "details-clear-btn") {
                                +LanguageConfig.getString("ui.puzzleBrowser.clearSelection")
                                onClickFunction = {
                                    browserSelectedPuzzleId = null
                                    render()
                                }
                            }
                            bookmarkButton(this@renderPuzzleBrowser, selId, withText = true)
                            div("detail-fields") {
                                fun FlowContent.detailRow(
                                    labelKey: String,
                                    lock: Boolean,
                                    fieldValue: String,
                                    inputId: String,
                                    multiline: Boolean = false
                                ) {
                                    div("detail-field-row") {
                                        span("detail-label") { +LanguageConfig.getString(labelKey) }
                                        if (!lock) {
                                            if (multiline) {
                                                textArea(classes = "detail-textarea") {
                                                    id = inputId
                                                    attributes["aria-label"] = LanguageConfig.getString(labelKey)
                                                    +fieldValue
                                                }
                                            } else {
                                                input(InputType.text, classes = "detail-input") {
                                                    id = inputId
                                                    attributes["aria-label"] = LanguageConfig.getString(labelKey)
                                                    value = fieldValue
                                                }
                                            }
                                        } else {
                                            span("detail-value detail-locked") {
                                                +(if (fieldValue.isBlank()) LanguageConfig.getString("ui.puzzleBrowser.metadataDash") else fieldValue)
                                            }
                                        }
                                    }
                                }
                                detailRow("ui.modals.puzzleInfo.titleLabel", locks.title, titleEff, "browser-detail-title")
                                detailRow("ui.modals.puzzleInfo.author", locks.author, authorEff, "browser-detail-author")
                                detailRow("ui.modals.puzzleInfo.contact", locks.authorContact, contactEff, "browser-detail-contact")
                                detailRow("ui.modals.puzzleInfo.description", locks.description, descEff, "browser-detail-description", multiline = true)
                            }
                            if (saved != null) {
                                div("detail-stats-row") {
                                    span("detail-label") { +LanguageConfig.getString("ui.puzzleBrowser.statsPlayTime") }
                                    span("detail-value") { +recordedTime(saved.elapsedTimeMs, saved.isCompleted, saved.timeUntracked) }
                                    span("detail-label") { +LanguageConfig.getString("ui.puzzleBrowser.statsMistakes") }
                                    span("detail-value") { +"${saved.mistakeCount}" }
                                    span("detail-label") { +LanguageConfig.getString("ui.puzzleBrowser.statsHints") }
                                    span("detail-value") { +"${saved.hintCount}" }
                                }
                                button(classes = "reset-puzzle-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.resetPuzzle")
                                    onClickFunction = {
                                        requestRestart(selId, openAfter = false)
                                    }
                                }
                            }
                            if (canSaveMetadata) {
                                button(classes = "save-metadata-btn") {
                                    +LanguageConfig.getString("ui.puzzleBrowser.saveMetadata")
                                    onClickFunction = {
                                        val t = (document.getElementById("browser-detail-title") as? HTMLInputElement)?.value?.trim() ?: ""
                                        val a = (document.getElementById("browser-detail-author") as? HTMLInputElement)?.value?.trim() ?: ""
                                        val c = (document.getElementById("browser-detail-contact") as? HTMLInputElement)?.value?.trim() ?: ""
                                        val d = (document.getElementById("browser-detail-description") as? HTMLTextAreaElement)?.value?.trim() ?: ""
                                        savePuzzleBrowserMetadata(selId, t, a, c, d)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How much of the chosen category is solved, whatever the list below hides, and where to go on. */
private fun FlowContent.categoryProgress(app: SudokuApp, puzzles: List<PuzzleDefinition>) {
    val category = app.selectedCategory
    val saves = GameStateManager.loadAllGames()
    val (solved, total) = catalogueProgress(category, PlayHistory.load().list, saves.values.filter { it.isCompleted }.map { it.puzzleId }.toSet()) ?: return
    div("category-progress") {
        p {
            +"${category.getLocalizedDisplayName()}: "
            +localized("ui.progress.solvedOf", "done" to solved, "total" to total)
        }
        bar(solved, total)
        val open = saves.values.filter { game -> !game.isCompleted && puzzles.any { it.id == game.puzzleId } }.maxByOrNull { it.lastPlayedTimestamp }
        val next = unstartedPuzzles(puzzles, saves.keys).firstOrNull()
        if (open != null || next != null) button(classes = "play-btn", type = ButtonType.button) {
            attributes["data-key"] = "category-next"
            +localized(if (open != null) "ui.progress.continueLast" else "ui.progress.playNext")
            onClickFunction = {
                if (open != null) GameStateManager.loadGame(open.puzzleId)?.let { app.resumeGame(it) } ?: app.render()
                else app.startNewGame(next!!)
            }
        }
    }
}

private fun FlowContent.missingBookmark(app: SudokuApp, id: String) {
    div("puzzle-item") {
        span("puzzle-title") { +(GameStateManager.loadGame(id)?.title?.ifBlank { null } ?: id) }
        span("status") { +localized("ui.bookmarks.missing") }
        bookmarkButton(app, id, of = id)
        if (GameStateManager.loadGame(id) != null) button(classes = "play-btn", type = ButtonType.button) {
            +localized("ui.puzzleBrowser.view")
            onClickFunction = { GameStateManager.loadGame(id)?.let { app.resumeGame(it) } }
        }
    }
}

private fun SudokuApp.requestDelete(id: String, name: String, custom: Boolean) {
    val stamp = GameStateManager.loadGame(id)?.lastPlayedTimestamp
    val action = if (custom) "deleteCustomPuzzle" else "deleteTitle"
    confirmRequest = ConfirmRequest(
        title = LanguageConfig.getString("ui.puzzleBrowser.$action"),
        message = name.ifBlank { id } + " — " + LanguageConfig.getString("ui.puzzleBrowser.deleteWarning"),
        confirmLabel = LanguageConfig.getString("ui.puzzleBrowser.confirmDelete")
    ) {
        val latest = GameStateManager.loadGame(id)
        if (latest?.lastPlayedTimestamp != stamp) {
            if (latest != null) resumeGame(latest) else render()
        } else {
            if (custom) {
                GameStateManager.deleteCustomPuzzle(id)
                Bookmarks.set(id, false)  // There is nothing left that it could lead to
                if (browserSelectedPuzzleId == id) browserSelectedPuzzleId = null
            }
            deleteSavedGame(id)
            val message = if (custom) "customPuzzleDeleted" else "gameDeleted"
            render()
            showToast(LanguageConfig.getString("ui.puzzleBrowser.$message"))
        }
    }
    render()
}
