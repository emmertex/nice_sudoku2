import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import adapter.GameEngine
import adapter.TechniqueMatchInfo
import view.*
import domain.*
import helpers.importExport.*
import i18n.LanguageConfig
import i18n.preloadLanguages
import kotlin.js.Date


class SudokuApp {
    internal val gameEngine = GameEngine()
    internal var selectedCell: Int? = null
        set(value) {
            field = value
            if (value != null) cursorCell = value
        }
    internal var cursorCell = 0  // The one cell Tab can reach: the last one selected or played
    internal var isNotesMode = false

    // Current game state
    internal var currentGame: SavedGameState? = null
    internal var solution: String? = null  // Background solved solution for mistake detection
    // One accumulated-time source plus one active-segment start (R9 fix)
    internal var accumulatedTime: Long = 0L  // Total elapsed from completed segments
    internal var segmentStart: Long? = null   // Start of current active segment (null when paused or completed)
    internal var clock: () -> Long = ::currentTimeMillis  // Time source for play time
    
    // UI state
    internal var currentScreen = AppScreen.GAME
    internal var selectedCategory: DifficultyCategory = DifficultyCategory.EASY
    internal var toastMessage: String? = null
    internal var toastTimeoutId: Int? = null
    internal var importDraft = ""  // Text in the import field, kept across renders
    
    // Highlight and Play mode state (loaded from preferences)
    internal var highlightMode = GameStateManager.getHighlightMode()
    internal var playMode = GameStateManager.getPlayMode()
    internal var currentTheme = GameStateManager.getTheme()
    internal var mistakeDetectionMode = GameStateManager.getMistakeDetectionMode()
    internal var candidateMode = GameStateManager.getCandidateMode()
    internal var hintPlacement = GameStateManager.getHintPlacement()
    internal var trackPlayTime = GameStateManager.getTrackPlayTime()
    internal var keepNumberSelected = GameStateManager.getKeepNumberSelected()
    internal var showTimer = GameStateManager.getShowTimer()
    internal var marksDisplay = GameStateManager.getMarksDisplay()
    internal var marksRevealed = false  // Hidden pencil marks were just edited, so show them for now
    internal var guidedHints = GameStateManager.getGuidedHints()
    internal var progressiveHints = GameStateManager.getProgressiveHints()
    internal var selectedNumbers1: MutableSet<Int> = mutableSetOf()  // Selected numbers (light blue)
    internal var multiSelectAction: MultiSelectAction = MultiSelectAction.CLEAR_SELECTED
    
    // Hint system state
    internal var showHints = false  // Whether hint panel is visible
    internal var selectedHintIndex: Int = 0  // Currently selected hint in the list
    internal var renderedSidebar = false  // Whether the hints on screen are in a sidebar (vs a card below)
    internal var isBackendAvailable = false  // Whether hint system can be used
    internal var expandedHintIndex: Int? = null  // Which hint is expanded in landscape mode (null = none)
    internal var isLoadingHints = false  // Whether backend is currently processing hints
    
    // Explanation overlay state
    internal var showExplanation = false  // Whether explanation overlay is visible
    internal var explanationStepIndex: Int = 0  // Current step in explanation
    
    // Hints revealed step by step
    internal var hintStage = HintStage.AREA
    internal var preparedHint: SteppedHint? = null

    // Interactive chain highlighting state
    internal var highlightedLinkIndex: Int? = null  // Index of link being highlighting (for SVG line)
    internal var highlightedNodeCell: Int? = null  // Cell index being highlighted from notation
    internal var highlightedNodeCandidate: Int? = null  // Candidate being highlighted from notation
    
    // Cached hint list for event delegation
    internal var currentHintList: List<TechniqueMatchInfo> = emptyList()
    
    // Modal state
    internal var showAboutModal = false
    internal var showHelpModal = false
    internal var showButtonHelpModal = false  // Quick reference modal for buttons/icons
    internal var showCompletionModal = false
    internal var completion: Completion? = null  // Set only by the move that finished the puzzle
    internal var confirmRequest: ConfirmRequest? = null  // Destructive action awaiting confirmation
    internal var nextGameOffer: NextGameOffer? = null    // Choices when a category has no new puzzles
    internal var showVersionModal = false
    internal var showPuzzleInfoModal = false
    internal var showPresets = false
    internal var chosenPreset: Preset? = null  // The one being looked at in the preset dialog
    internal var firstRun = false  // Until the first-run choice has been made or something else was opened

    // Accessibility: where focus goes next (a data-key), where it returns to after dialogs, and the last mode announced
    internal var focusRequest: String? = null
    internal val focusReturns = mutableListOf<FocusSpot?>()
    internal var announcedMode: String? = null
    private var shownWarning: String? = null
    internal var puzzleInfoTarget: Any? = null  // Puzzle or SavedGameState to show info for
    
    // Version info (loaded from CHANGELOG.md)
    internal var currentVersion: String = ""
    internal var changelogContent: String = ""
    internal var changelogLoading = false
    internal var changelogError: String? = null
    
    // Puzzle browser state
    internal var hideCompletedPuzzles = GameStateManager.getHideCompleted()
    internal var browserSelectedPuzzleId: String? = null

    /** Import/Export: "original" | "current" */
    internal var exportPanelScope: String = "current"
    /** Original: "81" | "coach"; Current: "729" | "891" | "coach" */
    internal var exportPanelSubKey: String = "coach"
    
    internal var showBookmarked = false  // Bookmarks of every category instead of one category

    // Daily challenge and progress screens
    internal var today: () -> CivilDate = ::systemToday
    internal var renderedToday: CivilDate? = null
    internal var showStreak = GameStateManager.getShowStreak()
    internal var dailySelected: CivilDate? = null  // Null follows today
    internal var dailyMonth: CivilDate? = null     // First day of the month on show; null for that of the selected date
    internal var progressSource = ResultSource.LIBRARY
    internal val learn = LearnState()
    /** Fingers that are down and have not moved, and when the last one came down. */
    private val tapStarts = mutableMapOf<Int, Pair<Double, Double>>()
    private var lastTouchStart = 0.0
    /** A redraw now would lose a click: a button or finger is down. One whose end was never reported is soon forgotten. */
    internal val pressing: Boolean get() = document.querySelector("#app button:active") != null || tapStarts.isNotEmpty() && Date.now() - lastTouchStart < 1000

    internal var review = SolveReview()
    internal val awaited = mutableSetOf<Pair<DifficultyCategory, AppScreen>>()  // Screens waiting for part of the library

    // Timer update interval
    internal var timerIntervalId: Int? = null
    internal var isPaused = false
    
    internal val appRoot: Element get() = document.getElementById("app")!!

    fun start() {
        // Apply the current theme
        applyTheme(currentTheme)

        // Before anything can restart or remove a finished game
        PlayHistory.importFinishedGames()
        PlayHistory.retryUnstored()

        // Set up keyboard listener
        document.addEventListener("keydown", { event ->
            val keyEvent = event.asDynamic()
            val key = keyEvent.key as String
            val ctrlKey = (keyEvent.ctrlKey as? Boolean) ?: false
            val shiftKey = (keyEvent.shiftKey as? Boolean) ?: false
            val altKey = (keyEvent.altKey as? Boolean) ?: false
            val metaKey = (keyEvent.metaKey as? Boolean) ?: false
            
            if (handleDialogKey(key, shiftKey)) {
                event.preventDefault()
                return@addEventListener
            }
            // Don't handle if focus is in an input/textarea
            val target = keyEvent.target
            // The browser presses the focused control with these
            if ((key == " " || key == "Enter") && (target as? HTMLElement)?.closest("button, a, summary, select, input[type=checkbox]") != null) return@addEventListener
            val tagName = (target?.tagName as? String)?.lowercase() ?: ""
            // Nothing is typed into a checkbox, so Escape and the shortcuts work there
            if ((tagName != "input" || target.type == "checkbox") && tagName != "textarea") {
                val grid = gameEngine.getCurrentGrid()
                val handled = KeyboardHandler.handleKeyPress(this, key, ctrlKey, shiftKey, altKey, metaKey, grid, event)
                if (handled) {
                    event.preventDefault()
                    event.stopPropagation()
                }
            }
        })
        
        // Fix for Firefox touch support - convert touchend to click.
        // We dispatch our own (untrusted) click; the browser still fires a
        // trailing "ghost" click for the same tap. Track when we synthesize so
        // the buster below can swallow that ghost.
        var lastSynthClickTime = 0.0
        // A swipe also ends in touchend, on the element it started from: only a still finger is a tap.
        // Tracked per finger, so that overlapping taps with two thumbs still register.
        fun changedTouches(event: Event): List<dynamic> {
            val touches = event.asDynamic().changedTouches
            return List(touches.length as Int) { touches[it] }
        }
        val passiveListener = js("{ passive: true }")
        document.addEventListener("touchstart", { event ->
            // A finger lifted from an element that was re-rendered meanwhile is never reported
            if (event.asDynamic().touches.length == 1) tapStarts.clear()
            for (touch in changedTouches(event)) tapStarts[touch.identifier as Int] = Pair(touch.clientX as Double, touch.clientY as Double)
            lastTouchStart = Date.now()
        }, passiveListener)
        document.addEventListener("touchmove", { event ->
            for (touch in changedTouches(event)) {
                val (x, y) = tapStarts[touch.identifier as Int] ?: continue
                val dx = (touch.clientX as Double) - x
                val dy = (touch.clientY as Double) - y
                if (dx * dx + dy * dy > 100.0) tapStarts.remove(touch.identifier as Int)
            }
        }, passiveListener)
        document.addEventListener("touchcancel", { event ->
            for (touch in changedTouches(event)) tapStarts.remove(touch.identifier as Int)
        }, passiveListener)
        document.addEventListener("touchend", { event ->
            val isTap = changedTouches(event).count { tapStarts.remove(it.identifier as Int) != null } > 0
            // Check if target or parent is a button or cell
            // The target can be the drawing of an icon, which is an Element but no HTMLElement
            val clickable = (event.target as? org.w3c.dom.Element)?.closest("button, .cell") as? HTMLElement
            if (clickable != null) {
                // Also after a short swipe, which the browser itself might still take for a tap
                if (event.cancelable) event.preventDefault()
                if (isTap) {
                    lastSynthClickTime = Date.now()
                    clickable.focus()  // As a mouse click would
                    clickable.click()
                }
            }
        }, js("{ passive: false }"))

        // Ghost-click buster: when a handler re-renders the whole screen
        // (innerHTML = ""), the browser's trailing trusted click from the same
        // tap can land on a freshly-rendered element at the same coordinates
        // (e.g. tapping "Menu" opens Settings, then the ghost click hits the
        // Settings "Back" button and bounces straight back to the paused game).
        // Swallow any trusted click that arrives right after our synthetic one.
        document.addEventListener("click", { event ->
            val clickEvent = event.asDynamic()
            val trusted = (clickEvent.isTrusted as? Boolean) ?: true
            if (trusted && Date.now() - lastSynthClickTime < 700.0) {
                event.preventDefault()
                event.stopPropagation()
                clickEvent.stopImmediatePropagation()
            }
        }, js("{ capture: true }"))
        
        // Global event delegation for chain notation interactions
        setupChainInteractionDelegation()
        
        window.addEventListener("resize", { refit() })
        // Web fonts change the height of the controls
        document.asDynamic().fonts?.ready?.then { refit() }
        
        // Set up window focus/blur listeners for auto-pause
        window.addEventListener("blur", {
            if (trackPlayTime && currentScreen == AppScreen.GAME && currentGame != null && !isPaused) {
                pauseGame()
            }
        })
        
        window.addEventListener("focus", {
            // Don't auto-resume - let user click to resume. Without a pause screen, catch up with other tabs here.
            if (!trackPlayTime && currentScreen == AppScreen.GAME) newerSave()?.let { resumeGame(it) }
        })
        
        // Handle shared game URLs when hash changes
        window.addEventListener("hashchange", {
            handleSharedGameLinkFromUrl(::showToast, ::importGameFromString)
        })
        
        // Check backend availability for hint system
        gameEngine.checkBackendAvailable { available ->
            isBackendAvailable = available
            // Only the hint panel shows this. Redrawing anything else could swallow a click in progress
            if (showHints) render()
        }
        
        // Set up callback for when hints are ready
        gameEngine.onHintsReady = {
            hintsReady()
        }
        
        // Set up callback for loading state changes
        gameEngine.onLoadingStateChanged = { isLoading ->
            isLoadingHints = isLoading
            render()  // Re-render to show/hide loading indicator
        }
        
        window.addEventListener("pagehide", { saveCurrentState(passive = true) })
        document.addEventListener("visibilitychange", {
            if (document.asDynamic().hidden == true) pauseGame() else refreshToday(returned = true)
        })
        watchDate()

        // Register the versioned offline shell.
        registerServiceWorker()
        
        // Load changelog and check for new version
        firstRun = GameStateManager.isFirstRun()
        loadChangelog()
        
        // Preload all puzzle categories for better UX
        PuzzleLibrary.preloadAll()
        
        // Handle shared game links from URL before resuming/starting a game
        if (handleSharedGameLinkFromUrl(::showToast, ::importGameFromString)) {
            return
        }
        
        if (firstRun) offerPresets() else openInitialGame()
    }

    /** Resume the last active game if it is unfinished, otherwise start a puzzle that has no saved game yet. */
    internal fun openInitialGame() {
        val saved = GameStateManager.getCurrentGameId()?.let { GameStateManager.loadGame(it) }
        if (saved != null && !saved.isCompleted && SudokuGrid.fromString(saved.puzzleString) != null) {
            resumeGame(saved)
        } else {
            startDefaultGame()
        }
    }

    internal fun render() {
        val focusState = captureFocus()
        val scrolled = scrollPosition()
        renderedToday = today()
        appRoot.innerHTML = ""
        
        // Stop timer when switching away from game screen
        if (currentScreen != AppScreen.GAME) {
            stopTimer()
        }
        
        when (currentScreen) {
            AppScreen.GAME -> renderGameScreen()
            AppScreen.PUZZLE_BROWSER -> renderPuzzleBrowser()
            AppScreen.IMPORT_EXPORT -> renderImportExport()
            AppScreen.SETTINGS -> renderSettings()
            AppScreen.DAILY -> renderDaily()
            AppScreen.PROGRESS -> renderProgress()
            AppScreen.LEARN -> renderLearn()
            AppScreen.REVIEW -> renderReview()
        }
        if (currentScreen != AppScreen.GAME) {
            document.title = "Nice Sudoku"
        }
        
        // About modal (can appear over any screen)
        if (showAboutModal) {
            renderAboutModal()
        }
        
        // Help modal (can appear over any screen)
        if (showHelpModal) {
            renderHelpModal()
        }
        
        // Button help modal (quick reference for game screen buttons)
        if (showButtonHelpModal) {
            renderButtonHelpModal()
        }
        
        // Completion modal (shown when puzzle is solved)
        if (showCompletionModal) {
            renderCompletionModal()
        }
        
        // Choices when a category has no new puzzles
        nextGameOffer?.let { renderNextGameModal(it) }

        // Version modal (shown on new version)
        if (showVersionModal) {
            renderVersionModal()
        }
        
        // Puzzle info modal
        if (showPuzzleInfoModal && puzzleInfoTarget != null) {
            renderPuzzleInfoModal(puzzleInfoTarget!!)
        }

        // Play styles, on the first run and from Settings
        if (showPresets) renderPresetModal()

        // Confirmation for destructive actions, above everything else
        confirmRequest?.let { renderConfirmModal(it) }
        
        GameStateManager.storageWarning?.let { message ->
            appRoot.append {
                div("storage-warning") {
                    // Read out when it appears, not again with every render
                    if (message != shownWarning) attributes["role"] = "alert"
                    +message
                    a {
                        +" Export recovery data"
                        attributes["download"] = "nice-sudoku-recovery.json"
                        try {
                            href = "data:application/json;charset=utf-8," + helpers.importExport.encodeURIComponent(GameStateManager.recoveryData())
                        } catch (_: Exception) { +" (storage unavailable)" }
                    }
                }
            }
        }
        shownWarning = GameStateManager.storageWarning

        // Before focus moves, so that nothing scrolls to a place that is about to change
        if (currentScreen == AppScreen.GAME) {
            applyBoardSize()
            watchLayout()
            announceMode()
        }
        // Redrawn in place, for example after a choice: stay where the player was reading
        if (scrolled.first == scrollPosition().first) appRoot.firstElementChild?.scrollTop = scrolled.second
        restoreFocus(focusState)

        // Tick while a game is being played; a completed game's time is final
        if (currentScreen == AppScreen.GAME && currentGame != null && !isGameCompleted()) {
            startTimer()
        } else {
            stopTimer()
        }
    }

    /** The screen on show and how far it is scrolled. */
    private fun scrollPosition(): Pair<String?, Double> = appRoot.firstElementChild.let { it?.getAttribute("data-screen") to (it?.scrollTop ?: 0.0) }

    /** Fit the board again. The hints are only drawn anew if they have to move between the sidebar and the card. */
    private fun refit() {
        if (currentScreen != AppScreen.GAME) return
        if (showHints && currentLayout().hintSidebar != renderedSidebar) render() else applyBoardSize()
    }

    private val layoutObserver: dynamic by lazy {
        val changed = { window.requestAnimationFrame { refit() } }
        js("typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(function () { changed(); })")
    }

    /** Refit when the window, the text size or the wording changes how much room the board has. */
    private fun watchLayout() {
        layoutObserver?.disconnect()
        for (part in listOf(".game-wrapper", ".game-header", ".action-line", ".controls")) {
            document.querySelector(part)?.let { layoutObserver?.observe(it) }
        }
    }

    private fun startTimer() {
        // Clear existing timer if any
        stopTimer()
        
        // Start new interval that updates every second
        timerIntervalId = window.setInterval({
            updateTimerDisplay()
        }, 1000)
    }
    
    private fun stopTimer() {
        timerIntervalId?.let { window.clearInterval(it) }
        timerIntervalId = null
    }
    
    private fun updateTimerDisplay() {
        // Only update if we're on the game screen with a game in progress
        if (currentScreen != AppScreen.GAME || currentGame == null || isGameCompleted()) {
            stopTimer()
            return
        }
        
        // Find and update the timer element
        val timerElement = document.querySelector(".timer") as? HTMLElement
        timerElement?.textContent = displayedPlayTime()
    }
    
    internal fun pauseGame() {
        if (!trackPlayTime || isPaused || currentGame == null || isGameCompleted()) return
        
        stopHintSearch()
        isPaused = true  // Before saving, so no new segment is opened
        saveCurrentState(passive = true)
        focusRequest = "resume"
        announce(localized("ui.gameScreen.paused"))
        render()
    }
    
    /** Go to another screen, leaving the game safe and paused if one is open. */
    internal fun openScreen(screen: AppScreen) {
        if (currentScreen == AppScreen.GAME) prepareLeaveGameScreen()
        if (screen == AppScreen.DAILY) {
            dailySelected = null
            dailyMonth = null
        }
        currentScreen = screen
        render()
    }

    internal fun resumeGame() {
        if (!trackPlayTime || !isPaused || currentGame == null) return

        // The same puzzle may have been played on in another tab while this one was paused
        newerSave()?.let { resumeGame(it); return }
        
        segmentStart = clock()
        isPaused = false
        focusRequest = "cell"
        announce(localized("ui.a11y.resumed"))
        render()
    }
    
    internal fun togglePause() {
        if (!trackPlayTime) return
        if (isPaused) {
            resumeGame()
        } else {
            pauseGame()
        }
    }
}

fun main() {
    // Set up global error handlers to prevent unhandled promise rejections
    // This prevents the webpack-dev-server overlay from showing errors on first launch
    window.addEventListener("unhandledrejection", { event ->
        // Silently handle unhandled promise rejections during initialization
        // These are often non-critical (e.g., failed network requests)
        val error = event.asDynamic().reason
        println("Unhandled promise rejection (suppressed): $error")
        event.preventDefault() // Prevent default error handling
    })
    
    window.addEventListener("error", { event ->
        // Only log errors, don't let them crash the app
        val error = event.asDynamic().error
        if (error != null) {
            println("Global error caught: $error")
        }
        // Don't prevent default - let browser handle critical errors
    })
    
    window.onload = {
        // Add styles
        val style = document.createElement("style")
        style.textContent = CSS_STYLES
        document.head?.appendChild(style)
        
        val language = preferredLanguage()
        preloadLanguages(listOfNotNull("en", language).distinct()).then {
            language?.let { LanguageConfig.setLanguage(it) }
            applyDocumentLanguage()
            SudokuApp().start()
            // The others are listed by name in the menu, and can be chosen there offline
            preloadLanguages(SUPPORTED_LANGUAGES)
        }
    }
}

private val SUPPORTED_LANGUAGES = setOf("en", "zh", "de", "es", "hi", "fr", "ar", "bn", "ru", "pt", "ur")

/**
 * The language of the URL path (such as /de/), else the one chosen earlier, else that of the browser. Null if the
 * app has none of them, which leaves English.
 */
private fun preferredLanguage(): String? {
    val pathname = window.location.pathname
    
    // Match language code at the start of the path: /en/, /en, /zh/, etc.
    val langMatch = Regex("^/([a-z]{2})(?:/|$)").find(pathname)
    val urlLang = langMatch?.groupValues?.getOrNull(1)
    
    val savedLang = try {
        window.localStorage.getItem("sudoku_language")
    } catch (e: Throwable) {
        null
    }
    return listOf(urlLang, savedLang, window.navigator.language.take(2).lowercase()).firstOrNull { it in SUPPORTED_LANGUAGES }
}

/** Tell the browser and screen readers the language, and lay the page out from the right for Arabic and Urdu. */
internal fun applyDocumentLanguage() {
    val root = document.documentElement ?: return
    root.setAttribute("lang", LanguageConfig.currentLanguage)
    root.setAttribute("dir", if (LanguageConfig.currentLanguage in setOf("ar", "ur")) "rtl" else "ltr")
}

/**
 * Update URL to include language code and save preference
 */
fun setLanguageWithUrl(languageCode: String) {
    val success = LanguageConfig.setLanguage(languageCode)
    if (success) {
        applyDocumentLanguage()
        // Save to localStorage
        try {
            window.localStorage.setItem("sudoku_language", languageCode)
        } catch (e: Throwable) {
            // Ignore localStorage errors
        }
        
        // Update URL path to include language
        val currentPath = window.location.pathname
        val hash = window.location.hash
        val search = window.location.search
        
        // Remove existing language prefix if present
        val pathWithoutLang = currentPath.replace(Regex("^/[a-z]{2}(?=/|$)"), "")
        val cleanPath = if (pathWithoutLang.isEmpty() || pathWithoutLang == "/") "/" else pathWithoutLang
        
        // Build new path with language prefix
        val newPath = "/$languageCode$cleanPath"
        
        // Use replaceState to update URL without navigation
        window.history.replaceState(null, "", "$newPath$search$hash")
    }
}

/**
 * Register service worker for offline support and PWA functionality.
 * Uses navigator.serviceWorker from the browser API.
 */
fun registerServiceWorker() {
    try {
        val sw = js("navigator.serviceWorker")
        if (sw != null) {
            sw.register("/service-worker.js").then({ registration ->
                println("Service worker registered: ${registration.scope}")
            }).catch({ error ->
                println("Service worker registration failed: $error")
            })
        }
    } catch (e: Throwable) {
        println("Service worker not available: ${e.message}")
    }
}
