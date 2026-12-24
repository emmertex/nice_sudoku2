import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import org.w3c.dom.Element
import view.Icon
import view.icon
import view.parseMarkdownToHtml
import domain.DailySchedule
import domain.PuzzleDefinition
import domain.SavedGameState
import domain.getLocalizedDisplayName
import i18n.LanguageConfig
import GameStateManager

/**
 * Extension functions for rendering modal dialogues in SudokuApp.
 * Note: Help modal is in HelpModal.kt due to its size.
 */

internal fun FlowContent.modalClose(close: () -> Unit) {
    button(classes = "modal-close", type = ButtonType.button) {
        attributes["aria-label"] = localized("ui.modals.completion.close")
        attributes["data-key"] = "modal-close"
        icon(Icon.CLOSE)
        onClickFunction = { close() }
    }
}

internal fun SudokuApp.renderAboutModal() {
    appRoot.append {
        div("modal-overlay") {
            onClickFunction = { event ->
                // Close when clicking overlay (not the modal content)
                if ((event.target as? Element)?.classList?.contains("modal-overlay") == true) {
                    showAboutModal = false
                    render()
                }
            }
            div("modal-content about-modal") {
                modalClose {
                    showAboutModal = false
                    render()
                }
                
                h1 { +LanguageConfig.getString("ui.modals.about.title") }
                
                p("about-tagline") {
                    +LanguageConfig.getString("ui.modals.about.tagline")
                }
                
                p("about-version") {
                    button(classes = "version-btn", type = ButtonType.button) {
                        attributes["data-key"] = "version"
                        +"${localized("ui.modals.about.version", "version" to APP_VERSION.removePrefix("v"))} · ${localized("ui.modals.version.title")}"
                        onClickFunction = {
                            showVersionModal = true
                            render()
                        }
                    }
                }

                p("about-description") {
                    +LanguageConfig.getString("ui.modals.about.description")
                }
                
                div("about-section") {
                    h3 { +LanguageConfig.getString("ui.modals.about.feedback") }
                    p {
                        +(LanguageConfig.getString("ui.modals.about.feedbackText") + " ")
                        a(href = "https://github.com/emmertex/nice_sudoku2", target = "_blank") {
                            +"github.com/emmertex/nice_sudoku2"
                        }
                    }
                }
                
                div("about-section") {
                    h3 { +LanguageConfig.getString("ui.modals.about.solvers") }
                    p {
                        +(LanguageConfig.getString("ui.modals.about.solversText") + " ")
                        strong { +"StormDoku" }
                    }
                    p {
                        a(href = "https://www.reddit.com/user/strmckr/", target = "_blank") {
                            +"reddit.com/user/strmckr"
                        }
                    }
                    p {
                        +"Reddit Wiki: "
                        a(href = "https://www.reddit.com/r/sudoku/wiki/index/", target = "_blank") {
                            +"r/sudoku wiki"
                        }
                    }
                    p {
                        +"StrmCkr's GitHub: "
                        a(href = "https://github.com/strmckr", target = "_blank") {
                            +"github.com/strmckr"
                        }
                    }
                }
                
                div("about-section") {
                    h3 { +LanguageConfig.getString("ui.modals.about.uiux") }
                    p {
                        +(LanguageConfig.getString("ui.modals.about.uiuxText") + " ")
                        a(href = "https://github.com/emmertex", target = "_blank") {
                            +"github.com/emmertex"
                        }
                    }
                }
                
                div("about-section") {
                    h3 { +LanguageConfig.getString("ui.modals.about.puzzles") }
                    p {
                        +(LanguageConfig.getString("ui.modals.about.puzzlesText") + " ")
                        a(href = "https://github.com/stephenostermiller/qqwing", target = "_blank") {
                            +"qqwing"
                        }
                    }
                }
            }
        }
    }
}

internal fun SudokuApp.renderCompletionModal() {
    val game = currentGame ?: return
    
    appRoot.append {
        div("modal-overlay") {
            onClickFunction = { event ->
                // Close when clicking overlay (not the modal content)
                if ((event.target as? Element)?.classList?.contains("modal-overlay") == true) {
                    showCompletionModal = false
                    render()
                }
            }
            div("modal-content completion-modal") {
                modalClose {
                    showCompletionModal = false
                    render()
                }
                
                div("completion-icon") { icon(Icon.CHECK) }
                h1 { +LanguageConfig.getString("ui.modals.completion.title") }
                
                div("completion-content") {
                    val daily = DailySchedule.dateOf(game.puzzleId)
                    p {
                        +(if (daily == null) LanguageConfig.getString("ui.modals.completion.message")
                            else localized("ui.daily.solved", "date" to shortDate(daily)))
                    }
                    completion?.improvementMs?.let { faster ->
                        p("personal-best") {
                            icon(Icon.STAR)
                            val category = game.category.getLocalizedDisplayName()
                            +(if (faster < 1000) localized("ui.progress.personalBestSlight", "category" to category)
                                else localized("ui.progress.personalBest", "category" to category, "time" to writtenDuration(faster)))
                        }
                    }
                    completion?.streak?.let { p("streak") { +localizedCount("ui.daily.streakCurrent", it.current) } }
                    
                    div("completion-stats") {
                        // A player who hid the clock did not ask for a time here either. It is under Progress
                        if (showTimer) div("stat") {
                            span("stat-icon") { icon(Icon.CLOCK) }
                            span("stat-label") { +LanguageConfig.getString("ui.modals.completion.time") }
                            span("stat-value") { +recordedTime(game.elapsedTimeMs, true, game.timeUntracked) }
                        }
                        div("stat") {
                            span("stat-icon") { icon(Icon.MISTAKE) }
                            span("stat-label") { +LanguageConfig.getString("ui.modals.completion.mistakes") }
                            span("stat-value") { +"${game.mistakeCount}" }
                        }
                        div("stat") {
                            span("stat-icon") { icon(Icon.HINT) }
                            span("stat-label") { +LanguageConfig.getString("ui.modals.completion.hints") }
                            span("stat-value") { +"${game.hintCount}" }
                        }
                        div("stat") {
                            span("stat-icon") { icon(Icon.STAR) }
                            span("stat-label") { +LanguageConfig.getString("ui.modals.completion.difficulty") }
                            span("stat-value") { +game.category.getLocalizedDisplayName() }
                        }
                    }
                }
                
                reviewOf(game)?.let { replay ->
                    button(classes = "review-solve", type = ButtonType.button) {
                        attributes["data-key"] = "review-solve"
                        // Where the player left from
                        if (review.returned) attributes["data-focus-first"] = "true"
                        +localized("ui.replay.offer")
                        onClickFunction = { openReview(replay.timeline.id) }
                    }
                }
                div("completion-actions") {
                    button(classes = "close-btn") {
                        +LanguageConfig.getString("ui.modals.completion.close")
                        onClickFunction = {
                            showCompletionModal = false
                            render()
                        }
                    }
                    if (DailySchedule.dateOf(game.puzzleId) != null) button(classes = "close-btn calendar-btn") {
                        +localized("ui.daily.calendar")
                        onClickFunction = {
                            showCompletionModal = false
                            openScreen(AppScreen.DAILY)
                        }
                    }
                    button(classes = "next-btn") {
                        +LanguageConfig.getString("ui.modals.completion.nextGame")
                        onClickFunction = {
                            showCompletionModal = false
                            loadNextUncompletedGame(game.category)
                        }
                    }
                }
            }
        }
    }
}

/** Ask before a destructive action. Cancel comes first, so it holds the initial focus. */
internal fun SudokuApp.renderConfirmModal(request: ConfirmRequest) {
    fun close(confirmed: Boolean) {
        confirmRequest = null
        if (confirmed) request.onConfirm() else render()
    }
    appRoot.append {
        div("modal-overlay") {
            onClickFunction = { event ->
                if ((event.target as? Element)?.classList?.contains("modal-overlay") == true) close(false)
            }
            div("modal-content completion-modal confirm-modal") {
                h1 { +request.title }
                div("completion-content") {
                    p { +request.message }
                }
                div("completion-actions") {
                    button(classes = "close-btn") {
                        +LanguageConfig.getString("ui.modals.restart.cancel")
                        onClickFunction = { close(false) }
                    }
                    button(classes = "next-btn") {
                        +request.confirmLabel
                        onClickFunction = { close(true) }
                    }
                }
            }
        }
    }
}

/** Shown instead of a next puzzle when every puzzle in the category already has a saved game. */
internal fun SudokuApp.renderNextGameModal(offer: NextGameOffer) {
    fun close(action: () -> Unit = { render() }) {
        nextGameOffer = null
        action()
    }
    val messageKey = if (offer.allCompleted) "completed" else "started"
    appRoot.append {
        div("modal-overlay") {
            onClickFunction = { event ->
                if ((event.target as? Element)?.classList?.contains("modal-overlay") == true) close()
            }
            div("modal-content completion-modal next-game-modal") {
                h1 { +categoryString("ui.modals.nextGame.${messageKey}Title", offer.category) }
                div("completion-content") {
                    p { +LanguageConfig.getString("ui.modals.nextGame.${messageKey}Message") }
                }
                div("completion-actions") {
                    offer.resumable?.let { saved ->
                        button(classes = "next-btn") {
                            +LanguageConfig.getString("ui.modals.nextGame.resume")
                            onClickFunction = {
                                close { GameStateManager.loadGame(saved.puzzleId)?.let { resumeGame(it) } ?: render() }
                            }
                        }
                    }
                    offer.suggestion?.let { puzzle ->
                        button(classes = "next-btn") {
                            +categoryString("ui.modals.nextGame.tryCategory", puzzle.category)
                            onClickFunction = { close { startNewGame(puzzle) } }
                        }
                    }
                    button(classes = "next-btn") {
                        +LanguageConfig.getString("ui.modals.nextGame.browse")
                        onClickFunction = {
                            close {
                                selectedCategory = offer.category
                                // Otherwise the list would be empty; the saved preference stays as it is
                                if (offer.allCompleted) hideCompletedPuzzles = false
                                currentScreen = AppScreen.PUZZLE_BROWSER
                                render()
                            }
                        }
                    }
                    button(classes = "close-btn") {
                        +LanguageConfig.getString("ui.modals.completion.close")
                        onClickFunction = { close() }
                    }
                }
            }
        }
    }
}

internal fun SudokuApp.renderVersionModal() {
    appRoot.append {
        div("modal-overlay") {
            onClickFunction = { event ->
                // Close when clicking overlay (not the modal content)
                if ((event.target as? Element)?.classList?.contains("modal-overlay") == true) {
                    closeVersionModal()
                }
            }
            div("modal-content version-modal") {
                modalClose {
                    closeVersionModal()
                }
                
                h1 { +LanguageConfig.getString("ui.modals.version.title") }
                
                // Render changelog content as formatted HTML
                div("changelog-content") {
                    when {
                        changelogLoading -> p { +"Loading release notes…" }
                        changelogError != null -> {
                            p { +(changelogError ?: "Release notes unavailable") }
                            button { +"Try again"; onClickFunction = { loadChangelog(); render() } }
                        }
                        changelogContent.isBlank() -> p { +"No release notes available." }
                        else -> unsafe { +parseMarkdownToHtml(changelogContent) }
                    }
                }
                
                div("version-actions") {
                    button(classes = "close-btn") {
                        +LanguageConfig.getString("ui.modals.version.gotIt")
                        onClickFunction = {
                            closeVersionModal()
                        }
                    }
                }
            }
        }
    }
}

private fun infoDash(): String = LanguageConfig.getString("ui.puzzleBrowser.metadataDash")

internal fun SudokuApp.renderPuzzleInfoModal(target: Any) {
    val data = when (target) {
        is PuzzleDefinition -> {
            val saved = GameStateManager.loadGame(target.id)
            InfoData(
                title = saved?.title?.takeIf { it.isNotBlank() } ?: target.title,
                author = saved?.author?.takeIf { it.isNotBlank() } ?: target.author,
                authorContact = saved?.authorContact?.takeIf { it.isNotBlank() } ?: target.authorContact,
                description = saved?.description?.takeIf { it.isNotBlank() } ?: target.description,
                difficulty = target.difficulty,
                category = target.category,
                puzzleId = target.id,
                quality = target.quality,
                techniques = target.techniques,
                url = target.url,
                playTime = saved?.let { recordedTime(it.elapsedTimeMs, it.isCompleted, it.timeUntracked) },
                mistakeCount = saved?.mistakeCount,
                hintCount = saved?.hintCount
            )
        }
        is SavedGameState -> {
            InfoData(
                title = gameTitle(target),
                author = target.author,
                authorContact = target.authorContact,
                description = target.description,
                difficulty = target.difficulty,
                category = target.category,
                puzzleId = target.puzzleId,
                quality = null,
                techniques = null,
                url = "",
                playTime = recordedTime(target.elapsedTimeMs, target.isCompleted, target.timeUntracked),
                mistakeCount = target.mistakeCount,
                hintCount = target.hintCount
            )
        }
        else -> return
    }
    val title = data.title
    val author = data.author
    val authorContact = data.authorContact
    val description = data.description
    val difficulty = data.difficulty
    val category = data.category
    val puzzleId = data.puzzleId
    val quality = data.quality
    val techniques = data.techniques
    val url = data.url
    
    appRoot.append {
        div("modal-overlay") {
            onClickFunction = { event ->
                if ((event.target as? Element)?.classList?.contains("modal-overlay") == true) {
                    showPuzzleInfoModal = false
                    puzzleInfoTarget = null
                    render()
                }
            }
            div("modal-content puzzle-info-modal") {
                modalClose {
                    showPuzzleInfoModal = false
                    puzzleInfoTarget = null
                    render()
                }
                h2 { +LanguageConfig.getString("ui.modals.puzzleInfo.title") }
                div("info-bookmark") {
                    bookmarkButton(this@renderPuzzleInfoModal, if (target is SavedGameState) boardOf(target) else puzzleId, withText = true)
                }
                
                div("info-grid") {
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.titleLabel") }
                        if (title.isNotBlank() && url.isNotEmpty()) {
                            a(href = url, target = "_blank", classes = "info-value link") {
                                +title
                            }
                        } else {
                            span("info-value") { +(if (title.isBlank()) infoDash() else title) }
                        }
                    }
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.author") }
                        span("info-value") { +(if (author.isBlank()) infoDash() else author) }
                    }
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.contact") }
                        when {
                            authorContact.isBlank() -> span("info-value") { +infoDash() }
                            authorContact.startsWith("http://") || authorContact.startsWith("https://") ->
                                a(href = authorContact, target = "_blank", classes = "info-value link") {
                                    +authorContact
                                }
                            authorContact.contains("@") ->
                                a(href = "mailto:$authorContact", classes = "info-value link") {
                                    +authorContact
                                }
                            else -> span("info-value") { +authorContact }
                        }
                    }
                    div("info-row full-width") {
                        span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.description") }
                        p("info-value description") { +(if (description.isBlank()) infoDash() else description) }
                    }
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.puzzleBrowser.statsPlayTime") }
                        span("info-value") {
                            +(data.playTime ?: infoDash())
                        }
                    }
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.puzzleBrowser.statsMistakes") }
                        span("info-value") {
                            +(data.mistakeCount?.let { "$it" } ?: infoDash())
                        }
                    }
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.puzzleBrowser.statsHints") }
                        span("info-value") {
                            +(data.hintCount?.let { "$it" } ?: infoDash())
                        }
                    }
                    
                    // Difficulty
                    if (difficulty > 0) {
                        div("info-row") {
                            span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.difficulty") }
                            span("info-value") { +"${difficulty}" }
                        }
                    }
                    
                    // Category
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.category") }
                        span("info-value category ${category.name.lowercase()}") { 
                            +category.getLocalizedDisplayName() 
                        }
                    }
                    
                    // Quality (if available)
                    if (quality != null) {
                        div("info-row") {
                            span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.quality") }
                            span("info-value") { +"${quality}/10" }
                        }
                    }
                    
                    // Puzzle ID
                    div("info-row") {
                        span("info-label") { +LanguageConfig.getString("ui.modals.puzzleInfo.puzzleId") }
                        span("info-value puzzle-id") { +puzzleId }
                    }
                    
                    // Techniques (if available)
                    if (!techniques.isNullOrEmpty()) {
                        div("info-section") {
                            h3 { +LanguageConfig.getString("ui.modals.puzzleInfo.techniquesUsed") }
                            div("techniques-list") {
                                techniques.entries.sortedByDescending { it.value }.forEach { (technique, count) ->
                                    div("technique-row") {
                                        span("technique-name") { +technique }
                                        span("technique-count") { +"×$count" }
                                    }
                                }
                            }
                        }
                    }
                }
                
                div("modal-actions") {
                    button(classes = "close-btn") {
                        +LanguageConfig.getString("ui.modals.puzzleInfo.close")
                        onClickFunction = {
                            showPuzzleInfoModal = false
                            puzzleInfoTarget = null
                            render()
                        }
                    }
                    // Only show play button for PuzzleDefinition
                    if (target is PuzzleDefinition) {
                        button(classes = "play-btn") {
                            val saved = GameStateManager.loadGame(target.id)
                            +LanguageConfig.getString(when {
                                saved == null -> "ui.modals.puzzleInfo.playPuzzle"
                                saved.isCompleted -> "ui.puzzleBrowser.view"
                                else -> "ui.puzzleBrowser.resume"
                            })
                            onClickFunction = {
                                showPuzzleInfoModal = false
                                puzzleInfoTarget = null
                                startNewGame(target)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Data class to hold puzzle info extracted from either PuzzleDefinition or SavedGameState
 */
private data class InfoData(
    val title: String,
    val author: String,
    val authorContact: String,
    val description: String,
    val difficulty: Float,
    val category: domain.DifficultyCategory,
    val puzzleId: String,
    val quality: Float?,
    val techniques: Map<String, Int>?,
    val url: String,
    val playTime: String? = null,
    val mistakeCount: Int? = null,
    val hintCount: Int? = null
)
