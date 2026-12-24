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
import kotlin.js.Date


class SudokuApp {
    internal val gameEngine = GameEngine()
    internal var selectedCell: Int? = null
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
    internal var selectedNumbers1: MutableSet<Int> = mutableSetOf()  // Selected numbers (light blue)
    internal var multiSelectAction: MultiSelectAction = MultiSelectAction.CLEAR_SELECTED
    
    // Hint system state
    internal var showHints = false  // Whether hint panel is visible
    internal var selectedHintIndex: Int = 0  // Currently selected hint in the list
    internal var useHintSidebar = false  // Place hints in a right-hand sidebar (vs a card below)
    internal var isBackendAvailable = false  // Whether hint system can be used
    internal var expandedHintIndex: Int? = null  // Which hint is expanded in landscape mode (null = none)
    internal var isLoadingHints = false  // Whether backend is currently processing hints
    
    // Explanation overlay state
    internal var showExplanation = false  // Whether explanation overlay is visible
    internal var explanationStepIndex: Int = 0  // Current step in explanation
    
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
    internal var confirmRequest: ConfirmRequest? = null  // Destructive action awaiting confirmation
    internal var nextGameOffer: NextGameOffer? = null    // Choices when a category has no new puzzles
    internal var showVersionModal = false
    internal var showPuzzleInfoModal = false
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
    
    // Timer update interval
    internal var timerIntervalId: Int? = null
    internal var isPaused = false
    
    internal val appRoot: Element get() = document.getElementById("app")!!

    fun start() {
        // Apply the current theme
        applyTheme(currentTheme)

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
            val tagName = (target?.tagName as? String)?.lowercase() ?: ""
            if (tagName != "input" && tagName != "textarea") {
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
        val tapStarts = mutableMapOf<Int, Pair<Double, Double>>()
        fun changedTouches(event: Event): List<dynamic> {
            val touches = event.asDynamic().changedTouches
            return List(touches.length as Int) { touches[it] }
        }
        val passiveListener = js("{ passive: true }")
        document.addEventListener("touchstart", { event ->
            // A finger lifted from an element that was re-rendered meanwhile is never reported
            if (event.asDynamic().touches.length == 1) tapStarts.clear()
            for (touch in changedTouches(event)) tapStarts[touch.identifier as Int] = Pair(touch.clientX as Double, touch.clientY as Double)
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
            val target = (event.target as? HTMLElement).takeIf { isTap }
            if (target != null) {
                // Check if target or parent is a button or cell
                val clickable = target.closest("button, .cell") as? HTMLElement
                if (clickable != null) {
                    event.preventDefault()
                    lastSynthClickTime = Date.now()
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
        
        // Resolve hint placement (sidebar vs card-below) from the user's preference
        // and, in Auto mode, from available space.
        useHintSidebar = resolveUseHintSidebar()

        // Re-evaluate placement on resize. The board itself fits via pure CSS now,
        // so JS only needs to re-render when the sidebar/below decision actually flips.
        var resizeTimeout: Int? = null
        window.addEventListener("resize", {
            resizeTimeout?.let { window.clearTimeout(it) }
            resizeTimeout = window.setTimeout({
                if (currentScreen == AppScreen.GAME) {
                    val next = resolveUseHintSidebar()
                    val flipped = next != useHintSidebar
                    useHintSidebar = next
                    // A full re-render re-runs applyBoardSize; otherwise just resize the board.
                    if (flipped && showHints) render() else applyBoardSize()
                }
            }, 100)
        })
        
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
            render()  // Re-render to update hint button state
        }
        
        // Set up callback for when hints are ready
        gameEngine.onHintsReady = {
            render()  // Re-render to show hints
        }
        
        // Set up callback for loading state changes
        gameEngine.onLoadingStateChanged = { isLoading ->
            isLoadingHints = isLoading
            render()  // Re-render to show/hide loading indicator
        }
        
        window.addEventListener("pagehide", { saveCurrentState(passive = true) })
        document.addEventListener("visibilitychange", {
            if (document.asDynamic().hidden == true) pauseGame()
        })

        // Register the versioned offline shell.
        registerServiceWorker()
        
        // Load changelog and check for new version
        loadChangelog()
        
        // Preload all puzzle categories for better UX
        PuzzleLibrary.preloadAll()
        
        // Handle shared game links from URL before resuming/starting a game
        if (handleSharedGameLinkFromUrl(::showToast, ::importGameFromString)) {
            return
        }
        
        openInitialGame()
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
        val focusState = captureDialogFocus()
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
        }
        toastMessage?.let { message ->
            appRoot.append {
                div("toast") {
                    attributes["role"] = "status"
                    +message
                }
            }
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

        // Confirmation for destructive actions, above everything else
        confirmRequest?.let { renderConfirmModal(it) }
        
        // Always show version number in bottom left corner (if loaded)
        if (currentVersion.isNotEmpty()) {
            renderVersionIndicator()
        }
        
        GameStateManager.storageWarning?.let { message ->
            appRoot.append {
                div("storage-warning") {
                    attributes["role"] = "alert"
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
        restoreDialogFocus(focusState)

        // Size the board for the current viewport + hint layout (sets --board-size).
        if (currentScreen == AppScreen.GAME) {
            applyBoardSize()
        }

        // Tick while a game is being played; a completed game's time is final
        if (currentScreen == AppScreen.GAME && currentGame != null && !isGameCompleted()) {
            startTimer()
        } else {
            stopTimer()
        }
    }

    /**
     * Resolve where the hint panel belongs (right-hand sidebar vs. a card below
     * the board) from the user's Hint Placement preference. AUTO decides from
     * available space via [computeUseHintSidebar]; SIDEBAR and BELOW force a
     * fixed layout.
     */
    internal fun resolveUseHintSidebar(): Boolean {
        return when (hintPlacement) {
            HintPlacement.SIDEBAR -> true
            HintPlacement.BELOW -> false
            HintPlacement.AUTO -> computeUseHintSidebar()
        }
    }

    /**
     * Decide whether hints belong in a right-hand sidebar (true) or a card below
     * the board (false). The rule is about *room*, not viewport aspect ratio:
     * place the board as it would sit in the below layout (limited by leftover
     * height), and use a sidebar only if that leaves enough horizontal slack for
     * a usable one. This is correct at every aspect ratio, unlike a fixed cutoff.
     */
    private fun computeUseHintSidebar(): Boolean {
        val w = window.innerWidth.toDouble()
        val h = window.innerHeight.toDouble()
        // Approx. non-board chrome stacked with the board in the below layout
        // (header + controls + number pad + gaps/padding).
        val chrome = 240.0
        val boardIfBelow = minOf(w, h - chrome)
        val slack = w - boardIfBelow
        return slack >= 300.0  // ~ sidebar min width (240–340) + gap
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
        timerElement?.textContent = "⏱ ${displayedPlayTime()}"
    }
    
    internal fun pauseGame() {
        if (!trackPlayTime || isPaused || currentGame == null || isGameCompleted()) return
        
        isPaused = true  // Before saving, so no new segment is opened
        saveCurrentState(passive = true)
        render()
    }
    
    internal fun resumeGame() {
        if (!trackPlayTime || !isPaused || currentGame == null) return

        // The same puzzle may have been played on in another tab while this one was paused
        newerSave()?.let { resumeGame(it); return }
        
        segmentStart = clock()
        isPaused = false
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
        
        // Detect language from URL path (e.g., /en/, /zh/, /de/, /es/)
        detectAndApplyLanguageFromUrl()
        
        // Start the app
        val app = SudokuApp()
        app.start()
    }
}

/**
 * Detect language from URL path and apply it
 * Supports paths like /en/, /zh/, /de/, /es/ or /en, /zh, etc.
 */
private fun detectAndApplyLanguageFromUrl() {
    val pathname = window.location.pathname
    val supportedLanguages = setOf("en", "zh", "de", "es", "hi", "fr", "ar", "bn", "ru", "pt", "ur")
    
    // Match language code at the start of the path: /en/, /en, /zh/, etc.
    val langMatch = Regex("^/([a-z]{2})(?:/|$)").find(pathname)
    val urlLang = langMatch?.groupValues?.getOrNull(1)
    
    if (urlLang != null && urlLang in supportedLanguages) {
        LanguageConfig.setLanguage(urlLang)
    } else {
        // Try to get language from localStorage or browser preference
        val savedLang = try {
            window.localStorage.getItem("sudoku_language")
        } catch (e: Throwable) {
            null
        }
        
        if (savedLang != null && savedLang in supportedLanguages) {
            LanguageConfig.setLanguage(savedLang)
        } else {
            // Default to browser language if supported
            val browserLang = window.navigator.language.take(2).lowercase()
            if (browserLang in supportedLanguages) {
                LanguageConfig.setLanguage(browserLang)
            }
            // Otherwise stays as "en" (default)
        }
    }
}

/**
 * Update URL to include language code and save preference
 */
fun setLanguageWithUrl(languageCode: String) {
    val success = LanguageConfig.setLanguage(languageCode)
    if (success) {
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
