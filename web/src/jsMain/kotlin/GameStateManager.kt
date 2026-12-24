import domain.*
import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.w3c.dom.get
import org.w3c.dom.set
import view.Theme
import MistakeDetectionMode
import CandidateMode
import HintPlacement

/**
 * Manages game state persistence in localStorage
 */
object GameStateManager {
    // Other tabs compare these stamps. Even two moves in one millisecond must be ordered.
    internal fun nextPlayTimestamp(previous: Long): Long =
        if (previous == Long.MAX_VALUE) previous else maxOf(currentTimeMillis(), previous + 1)

    var storageWarning: String? = null
        internal set
    private val unreadableKeys = mutableSetOf<String>()
    // Games begun while saves could not be read, so an existing save may not have been noticed
    private val startedBlind = mutableSetOf<String>()

    /** Everything this app has stored: games, daily challenges, results, bookmarks and preferences. */
    fun recoveryData(): String = json.encodeToString(
        (listOf(SAVED_GAMES_KEY, CUSTOM_PUZZLES_KEY) + storedKeys(STORAGE_PREFIX)).distinct().associateWith { localStorage.getItem(it) })

    /** Whether the last attempt to read the saved games worked, so that none are overlooked. */
    fun savesReadable(): Boolean = SAVED_GAMES_KEY !in unreadableKeys

    
    private const val SAVED_GAMES_KEY = "nice_sudoku_saved_games"
    // One key for each date, so a move rewrites one board, and version 1.5 never sees them among its games
    private const val DAILY_GAME_PREFIX = "nice_sudoku_daily_game_"
    private const val SHOW_STREAK_KEY = "nice_sudoku_show_streak"
    private const val CURRENT_GAME_KEY = "nice_sudoku_current_game"
    private const val HIGHLIGHT_MODE_KEY = "nice_sudoku_highlight_mode"
    private const val PLAY_MODE_KEY = "nice_sudoku_play_mode"
    private const val CUSTOM_PUZZLES_KEY = "nice_sudoku_custom_puzzles"
    private const val HIDE_COMPLETED_KEY = "nice_sudoku_hide_completed"
    private const val LAST_SEEN_VERSION_KEY = "nice_sudoku_last_seen_version"
    private const val THEME_KEY = "nice_sudoku_theme"
    private const val MISTAKE_DETECTION_KEY = "nice_sudoku_mistake_detection"
    private const val CANDIDATE_MODE_KEY = "nice_sudoku_candidate_mode"
    private const val TRACK_PLAY_TIME_KEY = "nice_sudoku_track_play_time"
    private const val HINT_PLACEMENT_KEY = "nice_sudoku_hint_placement"
    private const val KEEP_NUMBER_KEY = "nice_sudoku_keep_number_selected"
    private const val PRESET_KEY = "nice_sudoku_preset"
    private const val SHOW_TIMER_KEY = "nice_sudoku_show_timer"
    private const val MARKS_DISPLAY_KEY = "nice_sudoku_marks_display"
    private const val PROGRESSIVE_HINTS_KEY = "nice_sudoku_progressive_hints"
    private const val GUIDED_HINTS_KEY = "nice_sudoku_guided_hints"
    
    private val json = Json { 
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true  // Handles unknown enum values by using default
    }
    
    private fun dailyKey(puzzleId: String): String? = DailySchedule.dateOf(puzzleId)?.let { DAILY_GAME_PREFIX + it }

    private fun loadDailyGame(key: String): SavedGameState? = try {
        localStorage[key]?.let { json.decodeFromString<SavedGameState>(it) }.also { unreadableKeys.remove(key) }
    } catch (e: Throwable) {
        unreadableKeys.add(key)
        storageWarning = "Saved data could not be read. It has been preserved; export a recovery copy before making changes."
        null
    }

    private fun saveDailyGame(key: String, state: SavedGameState) {
        val existing = loadDailyGame(key)
        if (key in unreadableKeys) return
        if (state.puzzleId in startedBlind) {
            if (existing != null) return
            startedBlind.remove(state.puzzleId)
        }
        try {
            localStorage[key] = json.encodeToString(state)
        } catch (e: Throwable) {
            storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
        }
    }

    /** Finished games, daily ones included, whose result is still waiting to be stored. */
    fun gamesWithUnstoredResult(): List<SavedGameState> = try {
        val marker = "\"unstoredResult\":{"  // Looked for in the text first: reading every game takes longer
        (if (localStorage[SAVED_GAMES_KEY]?.contains(marker) == true) loadAllGames().values.filter { it.unstoredResult != null } else emptyList()) +
            storedKeys(DAILY_GAME_PREFIX).filter { localStorage[it]?.contains(marker) == true }.mapNotNull { loadDailyGame(it) }
    } catch (e: Throwable) { emptyList() }

    /**
     * Save a game state. A daily challenge is kept apart from the library, as its ID says.
     */
    fun saveGame(state: SavedGameState) {
        dailyKey(state.puzzleId)?.let { return saveDailyGame(it, state) }
        val games = loadAllGames().toMutableMap()
        if (SAVED_GAMES_KEY in unreadableKeys) return
        if (state.puzzleId in startedBlind) {
            // Readable again: keep a save that was there all along rather than replacing it
            if (state.puzzleId in games) return
            startedBlind.remove(state.puzzleId)
        }
        games[state.puzzleId] = state
        
        try {
            localStorage[SAVED_GAMES_KEY] = json.encodeToString(games)
        } catch (e: Throwable) {
            storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
            console.log("Error saving game: ${e.message}")
        }
    }
    
    /**
     * Load a specific saved game
     */
    fun loadGame(puzzleId: String): SavedGameState? {
        dailyKey(puzzleId)?.let { return loadDailyGame(it) }
        return loadAllGames()[puzzleId]
    }
    
    /**
     * Whether [state] is still the newest record of its game: neither deleted nor saved again since.
     */
    fun isLatest(state: SavedGameState): Boolean =
        loadGame(state.puzzleId)?.let { it.lastPlayedTimestamp <= state.lastPlayedTimestamp } == true

    /**
     * Load all saved games of the library, custom puzzles included. Daily challenges are not among them.
     */
    fun loadAllGames(): Map<String, SavedGameState> {
        return try {
            val data = localStorage[SAVED_GAMES_KEY]
            if (data != null) {
                json.decodeFromString<Map<String, SavedGameState>>(data).also { unreadableKeys.remove(SAVED_GAMES_KEY) }
            } else {
                unreadableKeys.remove(SAVED_GAMES_KEY)
                emptyMap()
            }
        } catch (e: Throwable) {
            unreadableKeys.add(SAVED_GAMES_KEY)
            storageWarning = "Saved data could not be read. It has been preserved; export a recovery copy before making changes."
            console.log("Error loading games: ${e.message}")
            emptyMap()
        }
    }
    
    /**
     * Delete a saved game
     */
    fun deleteGame(puzzleId: String) {
        dailyKey(puzzleId)?.let { key ->
            try { localStorage.removeItem(key) } catch (e: Throwable) { console.log("Error deleting game: ${e.message}") }
            return
        }
        val games = loadAllGames().toMutableMap()
        if (SAVED_GAMES_KEY in unreadableKeys) return
        games.remove(puzzleId)
        try {
            localStorage[SAVED_GAMES_KEY] = json.encodeToString(games)
        } catch (e: Throwable) {
            storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
            console.log("Error deleting game: ${e.message}")
        }
    }
    
    /**
     * Get summaries of all saved games (for list display)
     */
    fun getGameSummaries(): List<GameSummary> {
        return loadAllGames().values.map { state ->
            val (values, _) = SavedGameState.parseStateString(state.currentState)
            val filledCells = values.count { it != 0 }
            val totalCells = 81
            val givenCells = state.puzzleString.count { it != '0' && it != '.' }
            val solvableCells = totalCells - givenCells
            val solvedCells = filledCells - givenCells
            val progress = if (solvableCells > 0) (solvedCells * 100) / solvableCells else 100
            
            GameSummary(
                puzzleId = state.puzzleId,
                category = state.category,
                difficulty = state.difficulty,
                elapsedTimeMs = state.elapsedTimeMs,
                mistakeCount = state.mistakeCount,
                hintCount = state.hintCount,
                isCompleted = state.isCompleted,
                progressPercent = progress.coerceIn(0, 100),
                lastPlayedTimestamp = state.lastPlayedTimestamp,
                title = state.title,
                author = state.author,
                authorContact = state.authorContact,
                description = state.description,
                timeUntracked = state.timeUntracked
            )
        }.sortedByDescending { it.lastPlayedTimestamp }
    }
    
    /**
     * Get incomplete games only
     */
    fun getIncompleteGames(): List<GameSummary> {
        return getGameSummaries().filter { !it.isCompleted }
    }
    
    /**
     * Set current game ID
     */
    fun setCurrentGameId(puzzleId: String?) {
        try {
            if (puzzleId != null) {
                localStorage[CURRENT_GAME_KEY] = puzzleId
            } else {
                localStorage.removeItem(CURRENT_GAME_KEY)
            }
        } catch (e: Throwable) {
            console.log("Error saving current game: ${e.message}")
        }
    }
    
    /**
     * Get current game ID
     */
    fun getCurrentGameId(): String? {
        return try {
            localStorage[CURRENT_GAME_KEY]
        } catch (e: Throwable) {
            null
        }
    }
    
    /**
     * Save highlight mode preference
     */
    fun setHighlightMode(mode: HighlightMode) {
        localStorage[HIGHLIGHT_MODE_KEY] = mode.name
    }
    
    /**
     * Get saved highlight mode preference
     */
    fun getHighlightMode(): HighlightMode {
        return try {
            val name = localStorage[HIGHLIGHT_MODE_KEY]
            if (name != null) {
                // Migration: CELL was renamed to PLACED in v0.6.0
                val migratedName = if (name == "CELL") "PLACED" else name
                val mode = HighlightMode.valueOf(migratedName)
                // If we migrated, save the new value
                if (name == "CELL") {
                    setHighlightMode(mode)
                }
                mode
            } else {
                HighlightMode.PENCIL
            }
        } catch (e: Throwable) {
            HighlightMode.PENCIL
        }
    }
    
    /**
     * Save play mode preference
     */
    fun setPlayMode(mode: PlayMode) {
        localStorage[PLAY_MODE_KEY] = mode.name
    }
    
    /**
     * Get saved play mode preference
     */
    fun getPlayMode(): PlayMode {
        return try {
            val name = localStorage[PLAY_MODE_KEY]
            when (name) {
                "FAST", "CELL_FIRST", "PLACE" -> PlayMode.PLACE
                "ADVANCED", "MULTI_SELECT_NOTES" -> PlayMode.MULTI_SELECT_NOTES
                else -> PlayMode.PLACE
            }
        } catch (e: Throwable) {
            PlayMode.PLACE
        }
    }
    
    
    /**
     * Save hide completed preference
     */
    fun setHideCompleted(hide: Boolean) {
        try {
            localStorage[HIDE_COMPLETED_KEY] = hide.toString()
        } catch (e: Throwable) {
            console.log("Error saving hide completed preference: ${e.message}")
        }
    }
    
    /**
     * Get hide completed preference (default: true)
     */
    fun getHideCompleted(): Boolean {
        return try {
            localStorage[HIDE_COMPLETED_KEY]?.toBoolean() ?: true
        } catch (e: Throwable) {
            true
        }
    }
    
    /**
     * Get last seen version
     */
    fun getLastSeenVersion(): String? {
        return try {
            localStorage[LAST_SEEN_VERSION_KEY]
        } catch (e: Throwable) {
            null
        }
    }
    
    /**
     * Set last seen version
     */
    fun setLastSeenVersion(version: String) {
        try {
            localStorage[LAST_SEEN_VERSION_KEY] = version
        } catch (e: Throwable) {
            console.log("Error saving last seen version: ${e.message}")
        }
    }

    /**
     * Get theme preference (default: DARK)
     */
    fun getTheme(): Theme {
        return try {
            val name = localStorage[THEME_KEY]
            if (name != null) Theme.valueOf(name) else Theme.DARK
        } catch (e: Throwable) {
            Theme.DARK
        }
    }

    /**
     * Set theme preference
     */
    fun setTheme(theme: Theme) {
        try {
            localStorage[THEME_KEY] = theme.name
        } catch (e: Throwable) {
            console.log("Error saving theme preference: ${e.message}")
        }
    }
    
    /**
     * Get mistake detection mode preference (default: CANDIDATE)
     */
    fun getMistakeDetectionMode(): MistakeDetectionMode {
        return try {
            val name = localStorage[MISTAKE_DETECTION_KEY]
            if (name != null) MistakeDetectionMode.valueOf(name) else MistakeDetectionMode.CANDIDATE
        } catch (e: Throwable) {
            MistakeDetectionMode.CANDIDATE
        }
    }
    
    /**
     * Set mistake detection mode preference
     */
    fun setMistakeDetectionMode(mode: MistakeDetectionMode) {
        try {
            localStorage[MISTAKE_DETECTION_KEY] = mode.name
        } catch (e: Throwable) {
            console.log("Error saving mistake detection mode: ${e.message}")
        }
    }
    
    /**
     * Get candidate mode preference (default: AUTO)
     */
    fun getCandidateMode(): CandidateMode {
        return try {
            val name = localStorage[CANDIDATE_MODE_KEY]
            if (name != null) CandidateMode.valueOf(name) else CandidateMode.AUTO
        } catch (e: Throwable) {
            CandidateMode.AUTO
        }
    }
    
    /**
     * Set candidate mode preference
     */
    fun setCandidateMode(mode: CandidateMode) {
        try {
            localStorage[CANDIDATE_MODE_KEY] = mode.name
        } catch (e: Throwable) {
            console.log("Error saving candidate mode: ${e.message}")
        }
    }
    
    /**
     * Whether puzzle time is tracked and pause/resume UX is used (default: true).
     */
    fun getTrackPlayTime(): Boolean {
        return try {
            when (localStorage[TRACK_PLAY_TIME_KEY]) {
                null, "true" -> true
                "false" -> false
                else -> true
            }
        } catch (e: Throwable) {
            true
        }
    }
    
    fun setTrackPlayTime(enabled: Boolean) {
        try {
            localStorage[TRACK_PLAY_TIME_KEY] = if (enabled) "true" else "false"
        } catch (e: Throwable) {
            console.log("Error saving track play time preference: ${e.message}")
        }
    }

    /**
     * Get hint placement preference (default: AUTO - decided from available space).
     */
    fun getHintPlacement(): HintPlacement {
        return try {
            val name = localStorage[HINT_PLACEMENT_KEY]
            if (name != null) HintPlacement.valueOf(name) else HintPlacement.AUTO
        } catch (e: Throwable) {
            HintPlacement.AUTO
        }
    }

    /**
     * Set hint placement preference.
     */
    fun setHintPlacement(placement: HintPlacement) {
        try {
            localStorage[HINT_PLACEMENT_KEY] = placement.name
        } catch (e: Throwable) {
            console.log("Error saving hint placement preference: ${e.message}")
        }
    }
    
    private fun preference(key: String): String? = try { localStorage[key] } catch (e: Throwable) { null }

    private fun setPreference(key: String, value: String) {
        try {
            localStorage[key] = value
        } catch (e: Throwable) {
            console.log("Error saving $key: ${e.message}")
        }
    }

    /**
     * True when this browser has never held a game or a preference. Storage that cannot be read counts as used:
     * it could not remember that the first-run choice was made either.
     */
    fun isFirstRun(): Boolean = try {
        (0 until localStorage.length).mapNotNull { localStorage.key(it) }
            .none { it.startsWith(STORAGE_PREFIX) && it != LAST_SEEN_VERSION_KEY && it != PlayHistory.STATE_KEY }
    } catch (e: Throwable) {
        false
    }

    /** The play style last applied, or "SKIPPED". Informational: the individual preferences are what counts. */
    fun getPreset(): String? = preference(PRESET_KEY)
    fun setPreset(name: String) = setPreference(PRESET_KEY, name)

    /** Whether the clock is on the game screen (default: true). Time is recorded either way: see [getTrackPlayTime]. */
    fun getShowTimer(): Boolean = preference(SHOW_TIMER_KEY) != "false"
    fun setShowTimer(show: Boolean) = setPreference(SHOW_TIMER_KEY, "$show")

    /** Whether the daily streak is shown (default: false). It is worked out from the results either way. */
    fun getShowStreak(): Boolean = preference(SHOW_STREAK_KEY) == "true"
    fun setShowStreak(show: Boolean) = setPreference(SHOW_STREAK_KEY, "$show")

    fun getMarksDisplay(): MarksDisplay =
        MarksDisplay.entries.find { it.name == preference(MARKS_DISPLAY_KEY) } ?: MarksDisplay.ALWAYS
    fun setMarksDisplay(display: MarksDisplay) = setPreference(MARKS_DISPLAY_KEY, display.name)

    /** Whether hints open with their explanation instead of a list (default: false). */
    fun getGuidedHints(): Boolean = preference(GUIDED_HINTS_KEY) == "true"
    /** Whether a hint is revealed one step at a time (default: false). Play styles leave this alone. */
    fun getProgressiveHints(): Boolean = preference(PROGRESSIVE_HINTS_KEY) == "true"
    fun setProgressiveHints(on: Boolean) = setPreference(PROGRESSIVE_HINTS_KEY, "$on")

    fun setGuidedHints(guided: Boolean) = setPreference(GUIDED_HINTS_KEY, "$guided")

    /**
     * Whether a number stays selected after being entered into a selected cell (default: false).
     */
    fun getKeepNumberSelected(): Boolean {
        return try {
            localStorage[KEEP_NUMBER_KEY] == "true"
        } catch (e: Throwable) {
            false
        }
    }

    fun setKeepNumberSelected(keep: Boolean) {
        try {
            localStorage[KEEP_NUMBER_KEY] = keep.toString()
        } catch (e: Throwable) {
            console.log("Error saving number entry preference: ${e.message}")
        }
    }

    /**
     * Save a custom puzzle to the library
     * Updates existing puzzle if it already exists (by ID), otherwise adds new
     */
    fun saveCustomPuzzle(puzzle: PuzzleDefinition) {
        val puzzles = loadCustomPuzzles().toMutableList()
        if (CUSTOM_PUZZLES_KEY in unreadableKeys) return
        val existingIndex = puzzles.indexOfFirst { it.id == puzzle.id }
        
        if (existingIndex >= 0) {
            // Update existing puzzle
            puzzles[existingIndex] = puzzle
        } else {
            // Add new puzzle to beginning (most recent first)
            puzzles.add(0, puzzle)
        }
        
        try {
            localStorage[CUSTOM_PUZZLES_KEY] = json.encodeToString(puzzles)
        } catch (e: Throwable) {
            storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
            console.log("Error saving custom puzzle: ${e.message}")
        }
    }
    
    /**
     * Load all custom puzzles
     */
    fun loadCustomPuzzles(): List<PuzzleDefinition> {
        return try {
            val data = localStorage[CUSTOM_PUZZLES_KEY]
            if (data != null) {
                json.decodeFromString<List<PuzzleDefinition>>(data).also { unreadableKeys.remove(CUSTOM_PUZZLES_KEY) }
            } else {
                unreadableKeys.remove(CUSTOM_PUZZLES_KEY)
                emptyList()
            }
        } catch (e: Throwable) {
            unreadableKeys.add(CUSTOM_PUZZLES_KEY)
            storageWarning = "Saved data could not be read. It has been preserved; export a recovery copy before making changes."
            console.log("Error loading custom puzzles: ${e.message}")
            emptyList()
        }
    }
    
    /**
     * Delete a custom puzzle
     */
    fun deleteCustomPuzzle(puzzleId: String) {
        val puzzles = loadCustomPuzzles().toMutableList()
        if (CUSTOM_PUZZLES_KEY in unreadableKeys) return
        puzzles.removeAll { it.id == puzzleId }
        try {
            localStorage[CUSTOM_PUZZLES_KEY] = json.encodeToString(puzzles)
        } catch (e: Throwable) {
            storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
            console.log("Error deleting custom puzzle: ${e.message}")
        }
    }
    
    /**
     * Create a new saved game state from a puzzle.
     * 
     * The state format is: 81 values + 729 user eliminations
     * 
     * AUTO mode: 729 zeros = NO user eliminations, all candidates shown (auto-calculated)
     * MANUAL mode: 729 ones = ALL eliminated, start with blank pencil marks
     */
    fun createNewGame(puzzle: PuzzleDefinition, solution: String? = null): SavedGameState {
        val initialState = initialCurrentStateString(puzzle.puzzleString)
        if ((dailyKey(puzzle.id) ?: SAVED_GAMES_KEY) in unreadableKeys) startedBlind.add(puzzle.id)
        
        return SavedGameState(
            puzzleId = puzzle.id,
            puzzleString = puzzle.puzzleString,
            currentState = initialState,
            solution = solution,
            category = puzzle.category,
            difficulty = puzzle.difficulty,
            elapsedTimeMs = 0L,
            mistakeCount = 0,
            hintCount = 0,
            isCompleted = false,
            lastPlayedTimestamp = currentTimeMillis(),
            title = puzzle.title,
            author = puzzle.author,
            authorContact = puzzle.authorContact,
            description = puzzle.description,
            metadataImportLocks = puzzle.metadataImportLocks,
            attempt = PlayHistory.nextAttempt(puzzle.id),
            mistakesChecked = true,
            importedProgress = false
        )
    }

    /**
     * Fresh saved-state string for a puzzle (givens + elimination row per candidate mode).
     * Used for new games and reset-to-givens.
     */
    fun initialCurrentStateString(puzzleString: String): String {
        val candidateMode = getCandidateMode()
        val eliminationString = when (candidateMode) {
            CandidateMode.AUTO -> "0".repeat(729)
            CandidateMode.MANUAL -> "1".repeat(729)
        }
        return puzzleString.replace('.', '0') + eliminationString
    }
    
    /**
     * Update game state from current grid
     */
    fun updateGameState(
        currentGame: SavedGameState,
        grid: SudokuGrid,
        actionStack: List<String> = emptyList(),
        additionalTimeMs: Long = 0,
        newMistake: Boolean = false,
        newHint: Boolean = false
    ): SavedGameState {
        val stateString = SavedGameState.createStateString(grid)
        val isComplete = grid.isComplete && grid.isValid
        
        return currentGame.copy(
            currentState = stateString,
            actionStack = actionStack,
            elapsedTimeMs = currentGame.elapsedTimeMs + additionalTimeMs,
            mistakeCount = currentGame.mistakeCount + (if (newMistake) 1 else 0),
            hintCount = currentGame.hintCount + (if (newHint) 1 else 0),
            isCompleted = isComplete,
            lastPlayedTimestamp = nextPlayTimestamp(currentGame.lastPlayedTimestamp)
        )
    }
    
    /**
     * Check if a cell value is a mistake (doesn't match solution)
     */
    fun isMistake(solution: String?, cellIndex: Int, value: Int): Boolean {
        if (solution == null || cellIndex < 0 || cellIndex >= 81) return false
        val correctValue = solution[cellIndex].digitToIntOrNull() ?: return false
        return value != correctValue
    }
}

// currentTimeMillis() is defined in PlatformUtils.kt

