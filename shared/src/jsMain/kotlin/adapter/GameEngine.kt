package adapter

import domain.SudokuGrid
import domain.SudokuCell
import domain.SolutionFinder
import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.fetch.RequestInit
import kotlin.js.json

/**
 * JavaScript implementation that delegates to StormDoku backend API
 */
actual class GameEngine actual constructor() {
    
    private var boardRevision = 0L
    private var grid: SudokuGrid = SudokuGrid.empty()
        set(value) {
            field = value
            boardRevision++
            currentMatches = emptyMap()
            // Hints were for the board as it was. A failed search has nothing to outdate
            if (hintStatus == HintStatus.READY || hintStatus == HintStatus.NONE) hintStatus = HintStatus.STALE
        }
    private var currentMatches: Map<String, List<TechniqueMatchInfo>> = emptyMap()
    // Incremented on every hint request so out-of-order async responses can be discarded
    private var hintRequestGeneration: Int = 0
    /** What came of the last hint search. */
    var hintStatus: HintStatus = HintStatus.IDLE
        private set
    // Aborts the in-flight hint fetch when a newer hint request supersedes it
    private var hintAbort: dynamic = null
    private var selectedTechniqueKey: String? = null
    private var currentPuzzleString: String? = null  // Keep track of original puzzle
    
    // Action stack for undo functionality - stores Eureka notation actions
    // Format: "R{row}C{col}={value}" for placements, "R{row}C{col}<>{candidate}" for eliminations
    private val actionStack: MutableList<String> = mutableListOf()
    
    // Backend API base URL - configurable via window.STORMDOKU_API_URL
    // For production with reverse proxy: set to '' (empty string) for relative URLs
    // For local development: defaults to 'http://localhost:8181'
    private val apiBaseUrl: String = js("window.STORMDOKU_API_URL !== undefined ? window.STORMDOKU_API_URL : 'http://localhost:8181'") as String
    
    // Backend availability flag - checked on startup
    var isBackendAvailable: Boolean = false
        private set
    
    /** How long to wait for the backend. */
    internal var requestTimeoutMs = 30_000

    // Callback for when hints are ready (async)
    var onHintsReady: (() -> Unit)? = null
    
    // Callback for when loading state changes
    var onLoadingStateChanged: ((Boolean) -> Unit)? = null
    
    private val json = Json { 
        ignoreUnknownKeys = true 
        isLenient = true
    }
    
    /**
     * Check if backend API is available. Call this on app startup.
     */
    fun checkBackendAvailable(onResult: (Boolean) -> Unit) {
        MainScope().launch {
            isBackendAvailable = try {
                val response = apiGet("/health")
                response.contains("ok")
            } catch (e: Exception) {
                println("JS: Backend health check failed: ${e.message}")
                false
            }
            println("JS: Backend available: $isBackendAvailable")
            onResult(isBackendAvailable)
        }
    }
    
    actual fun loadPuzzle(puzzle: String): Boolean {
        // Synchronous local parsing - local state is authoritative
        val parsed = SudokuGrid.fromString(puzzle)
        return if (parsed != null) {
            cancelHintRequest()
            grid = parsed
            currentPuzzleString = puzzle  // Store for technique finding
            currentMatches = emptyMap()
            selectedTechniqueKey = null
            actionStack.clear()  // Clear action stack for new puzzle
            
            // Calculate candidates locally - this is the source of truth for gameplay
            grid = calculateAllCandidates(grid)
            
            // No backend sync for load - local is authoritative for deterministic state
            true
        } else {
            false
        }
    }
    
    actual fun setCellValue(cellIndex: Int, value: Int?) {
        val cell = grid.getCell(cellIndex)
        if (!cell.isGiven) {
            grid = grid.withCellValue(cellIndex, value)
            // Only remove the placed value from related cells - don't recalculate all candidates
            // This preserves manual eliminations the user has made
            if (value != null) {
                grid = removeCandidateFromPeers(grid, cellIndex, value)
            } else {
                // Clearing a value: recalculate so peers regain the digit as a candidate
                grid = calculateAllCandidates(grid)
            }
            
            // No backend sync for cell values - local is authoritative for gameplay
            // Backend is only used for hint/solve/grade operations that need it
        }
    }
    
    /**
     * Toggle a user elimination for a cell.
     * This is what gets called when the user manually toggles a pencil mark.
     * The user elimination is persisted and won't be lost when candidates are recalculated.
     */
    fun toggleCandidate(cellIndex: Int, candidate: Int) {
        val cell = grid.getCell(cellIndex)
        if (!cell.isGiven && !cell.isSolved) {
            grid = grid.toggleUserElimination(cellIndex, candidate)
        }
    }
    
    /**
     * Set user eliminations for a cell (overwrite existing eliminations).
     * Used when restoring saved game state.
     */
    fun setUserEliminations(cellIndex: Int, eliminations: Set<Int>) {
        val cell = grid.getCell(cellIndex)
        if (!cell.isGiven && !cell.isSolved) {
            grid = grid.withCellUserEliminations(cellIndex, eliminations)
        }
    }
    
    /**
     * @deprecated Use setUserEliminations instead for setting eliminations.
     * Set candidates for a cell (overwrite existing candidates)
     */
    fun toggleCandidate(cellIndex: Int, candidates: Set<Int>) {
        val cell = grid.getCell(cellIndex)
        if (!cell.isGiven && !cell.isSolved) {
            // Convert old-style "set shown candidates" to user eliminations
            // The eliminations are: all possible (1-9) minus what should be shown
            val eliminations = (1..9).toSet() - candidates
            grid = grid.withCellUserEliminations(cellIndex, eliminations)
        }
    }
    
    // Technique priority order (lower = simpler/preferred)
    private val techniquePriority = mapOf(
    // === BEGINNER (1-4): Singles + Intersection (pure scanning) ===
    "NAKED_SINGLE" to 1, "Naked Singles" to 1,           // Only one candidate in cell
    "HIDDEN_SINGLE" to 2, "Hidden Singles" to 2,         // Only place for a digit in house
    "POINTING_CANDIDATES" to 3, "Pointing Candidates" to 3, "Pointing Pairs" to 3,
    "CLAIMING_CANDIDATES" to 4, "Claiming Candidates" to 4, "Box/Line Reduction" to 4,

    // === EASY (5-7): Basic subsets ===
    "NAKED_PAIR" to 5, "Naked Pairs" to 5,               // Two cells, two candidates
    "NAKED_TRIPLE" to 6, "Naked Triples" to 6,           // Three cells, three candidates
    "HIDDEN_PAIR" to 7, "Hidden Pairs" to 7,             // Two candidates in only two cells

    // === MEDIUM (8-10): Harder subsets ===
    "HIDDEN_TRIPLE" to 8, "Hidden Triples" to 8,         // Three candidates in only three cells
    "NAKED_QUADRUPLE" to 9, "Naked Quadruples" to 9,     // Four cells, four candidates
    "HIDDEN_QUADRUPLE" to 10, "Hidden Quadruples" to 10, // Four candidates in only four cells

    // === TOUGH (11-15): Fish & single-digit patterns ===
    "X_WING_FISH" to 11, "X-Wing" to 11,                 // 2x2 fish - fundamental pattern
    "SKYSCRAPER_FISH" to 12, "Skyscraper" to 12,         // Two-string turbot fish
    "TWO_STRING_KITE_FISH" to 13, "2-String Kite" to 13, // Box + row/col intersection
    "FINNED_X_WING_FISH" to 14, "Finned X-Wing" to 14,   // X-Wing with extra candidate
    "SASHIMI_X_WING_FISH" to 15, "Sashimi X-Wing" to 15, // Finned X-Wing with missing candidate

    // === HARD (16-22): colouring, uniqueness, wings, swordfish ===
    "SIMPLE_COLOURING" to 16, "Simple Colouring" to 16,  // Single-digit colouring
    "UNIQUE_RECTANGLE" to 17, "Unique Rectangles" to 17, // Avoid deadly patterns
    "BUG" to 18,                                          // Bivalue Universal Grave
    "Y_WING" to 19, "XY-Wing" to 19,                     // Three bivalue cells forming wing
    "EMPTY_RECTANGLE" to 20, "Empty Rectangles" to 20,   // Box-based single-digit pattern
    "SWORDFISH_FISH" to 21, "Swordfish" to 21,           // 3x3 fish
    "FINNED_SWORDFISH_FISH" to 22, "Finned Swordfish" to 22,

    // === EXPERT (23-28): Advanced wings, chains, 3D Medusa ===
    "XYZ_WING" to 23, "XYZ Wing" to 23,                  // Three-cell wing with shared digit
    "X_CYCLES" to 24, "X-Cycles" to 24,                  // Single-digit nice loops
    "XY_CHAIN" to 25, "XY-Chain" to 25,                  // Chain of bivalue cells
    "WXYZ_WING" to 26, "WXYZ Wing" to 26,                // Four-cell wing pattern
    "JELLYFISH_FISH" to 27, "Jellyfish" to 27,           // 4x4 fish
    "MEDUSA_3D" to 28, "3D Medusa" to 28,                // Multi-digit colouring

    // === EXTREME (29-34): Franken/mutant fish, grouped techniques ===
    "GROUPED_X_CYCLES" to 29, "Grouped X-Cycles" to 29,  // X-Cycles with grouped links
    "FRANKEN_X_WING_FISH" to 30, "Franken X-Wing" to 30, // Fish using boxes
    "FINNED_FRANKEN_X_WING_FISH" to 31,                  // Franken X-Wing with fin
    "FINNED_MUTANT_X_WING_FISH" to 32,                   // Mutant fish with fin
    "FRANKEN_SWORDFISH_FISH" to 33,                      // 3x3 Franken fish
    "FINNED_JELLYFISH_FISH" to 34,                       // Jellyfish with fin

    // === DIABOLICAL (35-38): AIC, ALS, Sue-de-Coq, Forcing Chains ===
    "AIC" to 35, "Alternating Inference Chains" to 35,   // General inference chains
    "ALMOST_LOCKED_SETS" to 36, "Almost Locked Sets" to 36,
    "SUE_DE_COQ" to 37, "Sue-de-Coq" to 37,              // Two-sector disjoint subsets
    "FORCING_CHAINS" to 38, "Forcing Chains" to 38,      // Near trial-and-error
    )
    
    private val MAX_HINTS_TOTAL = 10
    private val MAX_HINTS_PER_TECHNIQUE = 3
    
    actual fun findAllTechniques() {
        findTechniquesWithFallback()
    }
    
    actual fun findBasicTechniques() {
        findTechniquesAsync(basicOnly = true)
    }
    
    /**
     * Try basic techniques first, fall back to all techniques if none found.
     * This ensures simpler techniques are shown before advanced ones.
     */
    private fun findTechniquesWithFallback() = searchHints { abort ->
        // The advanced search is slower, and only worth it when nothing simpler is left
        fetchTechniques(basicOnly = true, abort = abort).ifEmpty { fetchTechniques(basicOnly = false, abort = abort) }
    }

    /**
     * Run a hint search and keep its result only if it is still wanted: not cancelled, not replaced by a newer search,
     * and with the board unchanged. Always ends in a [hintStatus] that says what happened.
     */
    private fun searchHints(search: suspend (abort: dynamic) -> Map<String, List<TechniqueMatchInfo>>) {
        val generation = ++hintRequestGeneration
        val revision = boardRevision
        val abort = newHintAbort()
        currentMatches = emptyMap()
        hintStatus = HintStatus.LOADING
        MainScope().launch {
            if (generation != hintRequestGeneration) return@launch // Cancelled before it began
            onLoadingStateChanged?.invoke(true)
            val outcome = try {
                val found = filterAndLimitHints(search(abort))
                found to if (found.isEmpty()) HintStatus.NONE else HintStatus.READY
            } catch (e: Throwable) {  // A rejected fetch is a JavaScript error, not an Exception
                println("JS: Hint search failed: ${e.message}")
                null to failureOf(e)
            }
            if (generation != hintRequestGeneration) return@launch
            if (revision != boardRevision) {
                hintStatus = HintStatus.INTERRUPTED
                onLoadingStateChanged?.invoke(false)
                return@launch
            }
            // Without the solver, at least the cells with one candidate can be pointed out
            currentMatches = outcome.first ?: findLocalBasicTechniques()
            hintStatus = outcome.second
            onLoadingStateChanged?.invoke(false)
            onHintsReady?.invoke()
        }
    }

    private fun failureOf(e: Throwable): HintStatus = when (e) {
        is TimedOut -> HintStatus.TIMEOUT
        is HttpFailure -> when (e.status) {
            429 -> HintStatus.RATE_LIMITED
            503 -> HintStatus.BUSY
            408, 504 -> HintStatus.TIMEOUT
            502 -> HintStatus.OFFLINE  // The proxy is there, the solver is not
            else -> HintStatus.FAILED
        }
        is SearchFailure -> HintStatus.FAILED
        // fetch reports every connection problem as an error without a status
        else -> HintStatus.OFFLINE
    }

    /**
     * Filter hints: max 3 per technique, max 10 total, ordered by difficulty
     */
    private fun filterAndLimitHints(matches: Map<String, List<TechniqueMatchInfo>>): Map<String, List<TechniqueMatchInfo>> {
        // Flatten all hints with their technique names
        val allHints = matches.flatMap { (techniqueName, hints) ->
            hints.map { hint -> techniqueName to hint }
        }
        
        // Sort by technique priority (simpler first)
        val sortedHints = allHints.sortedBy { (techniqueName, _) ->
            techniquePriority[techniqueName] ?: 100 // Unknown techniques go last
        }
        
        // Limit per technique and total
        val techCounts = mutableMapOf<String, Int>()
        val filteredHints = mutableListOf<Pair<String, TechniqueMatchInfo>>()
        
        for ((techniqueName, hint) in sortedHints) {
            val currentCount = techCounts.getOrElse(techniqueName) { 0 }
            if (currentCount < MAX_HINTS_PER_TECHNIQUE && filteredHints.size < MAX_HINTS_TOTAL) {
                filteredHints.add(techniqueName to hint)
                techCounts[techniqueName] = currentCount + 1
            }
        }
        
        // Group back into map format
        return filteredHints.groupBy({ it.first }, { it.second })
    }
    
    /**
     * Check if a hint is still valid given the current grid state.
     * A hint is invalid if:
     * - Any of its solvedCells are already solved in the grid
     * - Any of its eliminations target candidates that are not present in displayCandidates
     *   (i.e., candidates the user has already manually eliminated)
     */
    private fun isHintValid(hint: TechniqueMatchInfo, grid: SudokuGrid): Boolean {
        // Check if any solved cells in the hint are already solved
        for (solvedCell in hint.solvedCells) {
            val cell = grid.getCell(solvedCell.cell)
            if (cell.isSolved) {
                return false // Cell is already solved
            }
        }
        
        // Check if any eliminations target candidates that are already eliminated
        for (elimination in hint.eliminations) {
            for (cellIndex in elimination.cells) {
                val cell = grid.getCell(cellIndex)
                if (!cell.isSolved && elimination.digit !in cell.displayCandidates) {
                    return false // Candidate already eliminated by user
                }
            }
        }
        
        return true
    }
    
    /**
     * Filter hints to remove those that are no longer valid given the current grid state.
     */
    private fun filterInvalidHints(matches: Map<String, List<TechniqueMatchInfo>>): Map<String, List<TechniqueMatchInfo>> {
        return matches.mapValues { (_, hints) ->
            hints.filter { hint -> isHintValid(hint, grid) }
        }.filterValues { it.isNotEmpty() }
    }
    
    /**
     * Abandon any hint search in flight and drop its results. The superseded request stays silent,
     * so the caller owns resetting its own loading indicator.
     */
    fun cancelHintRequest() {
        hintStatus = HintStatus.IDLE
        hintRequestGeneration++
        hintAbort?.abort()
        hintAbort = null
        currentMatches = emptyMap()
    }

    /** Stop a search in flight because the player turned to something else. Hints that already arrived are kept. */
    fun interruptHintRequest(): Boolean {
        if (hintStatus != HintStatus.LOADING) return false
        cancelHintRequest()
        hintStatus = HintStatus.INTERRUPTED
        return true
    }

    private fun newHintAbort(): dynamic {
        hintAbort?.abort()
        val controller = js("new AbortController()")
        hintAbort = controller
        return controller
    }

    /** Fetch techniques from the backend API. */
    private suspend fun fetchTechniques(basicOnly: Boolean, abort: dynamic = null): Map<String, List<TechniqueMatchInfo>> {
        // Use the /find endpoint which accepts full grid with candidates
        // This ensures backend sees the same candidate state as the frontend
        val request = FindTechniquesRequest(
            grid = sudokuGridToDto(grid),
            basicOnly = basicOnly
        )
        val response = apiPost("/api/techniques/find", request, abort)
        val result = json.decodeFromString<FindTechniquesResponse>(response)
        
        return if (result.success) {
            val allMatches = result.techniques.mapValues { (_, matches) ->
                matches.map { dto ->
                    TechniqueMatchInfo(
                        id = dto.id,
                        techniqueName = dto.techniqueName,
                        description = dto.description,
                        highlightCells = dto.highlightCells,
                        eliminations = dto.eliminations,
                        solvedCells = dto.solvedCells,
                        lines = dto.lines,
                        groups = dto.groups,
                        explanationSteps = dto.explanationSteps,
                        eurekaNotation = dto.eurekaNotation
                    )
                }
            }
            // Filter out hints that are no longer valid due to user eliminations or already-solved cells
            filterInvalidHints(allMatches)
        } else {
            throw SearchFailure(result.error)
        }
    }
    
    private fun findTechniquesAsync(basicOnly: Boolean) = searchHints { fetchTechniques(basicOnly, it) }

    private fun gridToPuzzleString(grid: SudokuGrid): String {
        return grid.cells.map { cell ->
            if (cell.isGiven && cell.value != null) cell.value.toString() else "0"
        }.joinToString("")
    }
    
    /**
     * Get current grid state as a puzzle string, including all solved cells (given + user-entered)
     */
    private fun getCurrentStateString(grid: SudokuGrid): String {
        return grid.cells.map { cell ->
            if (cell.isSolved && cell.value != null) cell.value.toString() else "0"
        }.joinToString("")
    }
    
    private fun findLocalBasicTechniques(): Map<String, List<TechniqueMatchInfo>> {
        val matches = mutableMapOf<String, MutableList<TechniqueMatchInfo>>()
        
        // Find naked singles locally using displayCandidates (what user sees)
        for (cellIndex in 0 until 81) {
            val cell = grid.getCell(cellIndex)
            if (!cell.isSolved && cell.displayCandidates.size == 1) {
                val value = cell.displayCandidates.first()
                matches.getOrPut("NAKED_SINGLE") { mutableListOf() }.add(
                    TechniqueMatchInfo(
                        id = "local-ns-$cellIndex",
                        techniqueName = "Naked Single",
                        description = "R${cellIndex/9 + 1}C${cellIndex%9 + 1} = $value",
                        highlightCells = listOf(cellIndex),
                        eliminations = emptyList(),
                        solvedCells = listOf(SolvedCellDto(cellIndex, value))
                    )
                )
            }
        }
        
        println("JS: Found ${matches.values.flatten().size} local basic technique matches")
        return matches
    }
    
    actual fun applyBasicTechniques() {
        val firstMatch = getHints().firstOrNull()
        if (firstMatch != null) {
            applyTechniqueById(firstMatch.id)
        }
    }
    
    private fun applyTechniqueById(techniqueId: String) {
        val revision = boardRevision
        MainScope().launch {
            try {
                val request = ApplyTechniqueRequest(
                    grid = sudokuGridToDto(grid),
                    techniqueId = techniqueId
                )
                val response = apiPost("/api/techniques/apply", request)
                val result = json.decodeFromString<ApplyTechniqueResponse>(response)
                if (revision != boardRevision) return@launch
                
                if (result.success && result.grid != null) {
                    // Don't replace the whole grid - just apply the technique's changes
                    // This preserves user eliminations and local candidate state
                    val backendGrid = gridDtoToSudokuGrid(result.grid)
                    applyTechniqueChanges(backendGrid)
                    currentMatches = emptyMap()
                    println("JS: Applied technique from backend")
                } else {
                    println("JS: Failed to apply technique: ${result.error}")
                    // Try local application for basic techniques
                    applyLocalTechnique(techniqueId)
                }
            } catch (e: Exception) {
                println("JS: Backend unavailable for applyTechnique: ${e.message}")
                if (revision != boardRevision) return@launch
                applyLocalTechnique(techniqueId)
            }
        }
    }
    
    /**
     * Apply technique changes from backend grid to local grid.
     * Only applies new solved values and eliminations, preserving user state.
     */
    private fun applyTechniqueChanges(backendGrid: SudokuGrid) {
        var changed = false
        for (i in 0 until 81) {
            val backendCell = backendGrid.getCell(i)
            val localCell = grid.getCell(i)
            
            // Apply solved values
            if (backendCell.value != null && localCell.value == null && !localCell.isGiven) {
                grid = grid.withCellValue(i, backendCell.value)
                grid = removeCandidateFromPeers(grid, i, backendCell.value)
                changed = true
            }
            
            // Apply eliminations from technique (not user eliminations)
            if (!backendCell.isSolved && !localCell.isSolved) {
                // Find digits that backend eliminated but local still has
                val techniqueEliminations = localCell.candidates - backendCell.candidates
                for (digit in techniqueEliminations) {
                    if (digit !in localCell.userEliminations) {
                        // This was a technique elimination, not user - add to user eliminations
                        grid = grid.withCellUserEliminations(i, grid.getCell(i).userEliminations + digit)
                        changed = true
                    }
                }
            }
        }
        
        // Recalculate candidates if any changes were made
        if (changed) {
            grid = calculateAllCandidates(grid)
        }
    }
    
    private fun applyLocalTechnique(techniqueId: String) {
        if (techniqueId.startsWith("local-")) {
            val match = currentMatches.values.flatten().find { it.id == techniqueId }
            if (match != null) {
                // Apply solved cells
                for (solved in match.solvedCells) {
                    grid = grid.withCellValue(solved.cell, solved.digit)
                }
                // Apply eliminations as user eliminations
                for (elim in match.eliminations) {
                    for (cell in elim.cells) {
                        val currentCell = grid.getCell(cell)
                        if (!currentCell.isSolved) {
                            // Add to user eliminations instead of modifying auto-candidates
                            val newEliminations = currentCell.userEliminations + elim.digit
                            grid = grid.withCellUserEliminations(cell, newEliminations)
                        }
                    }
                }
                // Recalculate candidates after placing values (but keep user eliminations)
                grid = calculateAllCandidates(grid)
                currentMatches = emptyMap()
            }
        }
    }
    
    actual fun solve() {
        val revision = boardRevision
        MainScope().launch {
            try {
                val request = SolveRequest(grid = sudokuGridToDto(grid))
                val response = apiPost("/api/puzzle/solve", request)
                val result = json.decodeFromString<SolveResponse>(response)
                if (revision != boardRevision) return@launch
                
                if (result.success && result.hasSolution && result.grid != null) {
                    grid = gridDtoToSudokuGrid(result.grid)
                    println("JS: Solved puzzle via backend")
                } else {
                    println("JS: Backend solve failed: ${result.error}")
                    // Fall back to local brute force
                    val solution = bruteForceSolve(grid)
                    if (solution != null) {
                        grid = solution
                    }
                }
            } catch (e: Exception) {
                println("JS: Backend unavailable for solve: ${e.message}")
                if (revision != boardRevision) return@launch
                val solution = bruteForceSolve(grid)
                if (solution != null) {
                    grid = solution
                }
            }
        }
    }
    
    /**
     * Get solution string for mistake detection, off the current call stack.
     * @param onComplete Called with the solution string, or null when the puzzle has no single verified solution
     */
    fun getSolutionString(onComplete: (String?) -> Unit) {
        val puzzle = currentPuzzleString ?: gridToPuzzleString(grid)
        MainScope().launch {
            onComplete(SolutionFinder.uniqueSolution(puzzle))
        }
    }
    
    /**
     * Grade a puzzle to determine its difficulty.
     * Returns Triple(maxDifficulty, solution, techniques).
     * @param onStatus Called with status updates
     * @param onComplete Called with (difficulty, solution, techniques) or (0, null, emptyMap) if failed
     */
    fun gradePuzzle(
        puzzleString: String,
        onStatus: ((String) -> Unit)? = null,
        onComplete: (Int, String?, Map<String, Int>) -> Unit
    ) {
        MainScope().launch {
            val result = gradePuzzleAsync(puzzleString, onStatus)
            onComplete(result.first, result.second, result.third)
        }
    }
    
    private suspend fun gradePuzzleAsync(
        puzzleString: String,
        onStatus: ((String) -> Unit)?
    ): Triple<Int, String?, Map<String, Int>> {
        if (!isBackendAvailable) {
            println("JS: Backend not available for grading")
            return Triple(0, null, emptyMap())
        }
        
        onStatus?.invoke("Grading puzzle difficulty...")
        try {
            val request = GradePuzzleRequest(puzzle = puzzleString)
            val response = apiPost("/api/techniques/grade", request)
            val result = json.decodeFromString<GradePuzzleResponse>(response)
            
            if (!result.success) {
                println("JS: Grade failed: ${result.error}")
                return Triple(0, null, emptyMap())
            }
            
            // Convert techniques list to map
            val techniques = result.techniques.associate { it.technique to it.count }
            
            // Get solution if puzzle was solved
            val solution = if (result.solved) {
                SolutionFinder.uniqueSolution(puzzleString)
            } else {
                null
            }
            
            println("JS: Graded puzzle - maxDifficulty=${result.maxDifficulty}, steps=${result.totalSteps}, solved=${result.solved}")
            return Triple(result.maxDifficulty, solution, techniques)
        } catch (e: Exception) {
            println("JS: Backend unavailable for gradePuzzle: ${e.message}")
            return Triple(0, null, emptyMap())
        }
    }
    
    actual fun selectTechnique(technique: String) {
        selectedTechniqueKey = technique
    }
    
    actual fun getCurrentGrid(): SudokuGrid {
        return grid
    }
    
    actual fun getMatches(): Map<String, List<Any>> {
        return currentMatches.mapValues { it.value as List<Any> }
    }
    
    actual fun getSelectedTechnique(): String? {
        return selectedTechniqueKey
    }
    
    actual fun clearMatches() {
        currentMatches = emptyMap()
        selectedTechniqueKey = null
    }
    
    /**
     * Get all current technique matches as a flat list
     */
    fun getHints(): List<TechniqueMatchInfo> {
        // Re-validate against the current grid: the grid may have changed since these
        // matches were fetched (e.g. the user applied one hint from a multi-hint list, or
        // candidates auto-updated), making some eliminations already-done and the hint stale.
        return filterInvalidHints(currentMatches).values.flatten()
    }
    
    // ===== Action Stack (Undo) =====
    
    /**
     * Record an action in Eureka notation for undo functionality.
     * @param action The action in Eureka notation (e.g., "R1C5=7" or "R3C8<>4")
     */
    fun recordAction(action: String) {
        actionStack.add(action)
    }
    
    /**
     * Create an action string for a placement.
     * @param cellIndex The cell index (0-80)
     * @param value The value placed (1-9)
     * @param previousCandidates Retained for source compatibility; exact eliminations are captured from the cell.
     * @return Notation string with exact eliminations, including an explicitly blank set.
     */
    fun createPlacementAction(cellIndex: Int, value: Int, previousCandidates: Set<Int> = emptySet()): String {
        val row = cellIndex / 9 + 1  // 1-indexed for Eureka
        val col = cellIndex % 9 + 1
        val eliminations = grid.getCell(cellIndex).userEliminations.sorted().joinToString(",")
        return "R${row}C${col}=$value;e:$eliminations"
    }

    /**
     * Create an action string for clearing a placed value.
     * Undo restores [previousValue].
     * @return Notation string (e.g., "R1C5#7")
     */
    fun createClearAction(cellIndex: Int, previousValue: Int): String {
        val row = cellIndex / 9 + 1
        val col = cellIndex % 9 + 1
        return "R${row}C${col}#$previousValue"
    }
    
    /**
     * Create an action string for a candidate elimination.
     * @param cellIndex The cell index (0-80)
     * @param candidate The candidate eliminated (1-9)
     * @return Eureka notation string (e.g., "R3C8<>4")
     */
    fun createEliminationAction(cellIndex: Int, candidate: Int): String {
        val row = cellIndex / 9 + 1  // 1-indexed for Eureka
        val col = cellIndex % 9 + 1
        return "R${row}C${col}<>$candidate"
    }
    
    /**
     * Create an action string for adding a candidate (note).
     * @param cellIndex The cell index (0-80)
     * @param candidate The candidate added (1-9)
     * @return Notation string (e.g., "R3C8>4")
     */
    fun createAddCandidateAction(cellIndex: Int, candidate: Int): String {
        val row = cellIndex / 9 + 1  // 1-indexed for Eureka
        val col = cellIndex % 9 + 1
        return "R${row}C${col}>$candidate"
    }
    
    /**
     * Create an action string for clearing multiple candidates at once (erase gesture).
     * This groups multiple eliminations into one undo entry (R11 fix).
     * @param cellIndex The cell index (0-80)
     * @param candidates The set of candidates being cleared
     * @return Notation string (e.g., "R3C8<>2,4,6")
     */
    fun createClearCandidatesAction(cellIndex: Int, candidates: Set<Int>): String {
        val row = cellIndex / 9 + 1  // 1-indexed for Eureka
        val col = cellIndex % 9 + 1
        val candidatesStr = candidates.joinToString(",")
        return "R${row}C${col}<>$candidatesStr"
    }
    
    /**
     * Make all changes of a hint as one step: digits are placed, candidates removed. Undo takes the whole step back.
     * Changes that are already there are left out, so that undo restores exactly what was changed.
     * @return false if there was nothing to change
     */
    fun applyAsOneStep(placements: List<Pair<Int, Int>>, removals: List<Pair<Int, Int>>): Boolean {
        val parts = mutableListOf<String>()
        for ((cellIndex, digits) in removals.groupBy({ it.first }, { it.second })) {
            val cell = grid.getCell(cellIndex)
            val present = digits.filter { !cell.isSolved && it in cell.displayCandidates }.distinct().sorted()
            if (present.isEmpty()) continue
            parts += createClearCandidatesAction(cellIndex, present.toSet())
            present.forEach { toggleCandidate(cellIndex, it) }
        }
        for ((cellIndex, value) in placements) {
            if (grid.getCell(cellIndex).isSolved) continue
            parts += createPlacementAction(cellIndex, value)
            setCellValue(cellIndex, value)
        }
        if (parts.isEmpty()) return false
        recordAction(parts.joinToString(STEP_SEPARATOR))
        return true
    }

    /**
     * Pop the last action from the stack.
     * @return The last action string, or null if stack is empty
     */
    fun popAction(): String? {
        return if (actionStack.isNotEmpty()) {
            actionStack.removeAt(actionStack.size - 1)
        } else {
            null
        }
    }
    
    /**
     * Check if there are any actions to undo.
     */
    fun canUndo(): Boolean = actionStack.isNotEmpty()
    
    /**
     * Undo the last action by parsing it and reversing the effect.
     * @return true if an action was undone, false if stack was empty
     */
    fun undoLastAction(): Boolean {
        val action = popAction() ?: return false
        // Several changes made as one step are taken back together, the last one first
        val parts = action.split(STEP_SEPARATOR)
        return parts.asReversed().map(::undoAction).any { it }
    }

    private fun undoAction(action: String): Boolean {
        // Parse the action
        // Placement format: R{row}C{col}={value} or R{row}C{col}={value};{candidates}
        // Clear format: R{row}C{col}#{previousValue}
        // Elimination format: R{row}C{col}<>{candidate}
        // Add candidate format: R{row}C{col}>{candidate}
        
        val placementRegex = Regex("""R([1-9])C([1-9])=([1-9])(?:;(e:)?([1-9,]*))?""")
        val clearRegex = Regex("""R(\d)C(\d)#(\d)""")
        // R11 fix: Handle both single and multi-candidate elimination format
        val eliminationRegex = Regex("""R(\d)C(\d)<>([\d,]+)""")
        val addCandidateRegex = Regex("""R(\d)C(\d)>(\d)""")
        
        val placementMatch = placementRegex.matchEntire(action)
        val clearMatch = clearRegex.matchEntire(action)
        val eliminationMatch = eliminationRegex.matchEntire(action)
        val addCandidateMatch = addCandidateRegex.matchEntire(action)
        
        when {
            placementMatch != null -> {
                // Undo a placement: remove the value from the cell and restore previous notes
                val row = placementMatch.groupValues[1].toInt() - 1  // Convert back to 0-indexed
                val col = placementMatch.groupValues[2].toInt() - 1
                val cellIndex = row * 9 + col
                val exactEliminations = placementMatch.groupValues[4] == "e:"
                val candidatesStr = placementMatch.groupValues[5]
                
                val cell = grid.getCell(cellIndex)
                if (!cell.isGiven) {
                    // Remove the value
                    grid = grid.withCellValue(cellIndex, null)
                    
                    if (exactEliminations || candidatesStr.isNotEmpty()) {
                        val digits = candidatesStr.split(",").mapNotNull { it.toIntOrNull() }.toSet()
                        grid = grid.withCellUserEliminations(cellIndex,
                            if (exactEliminations) digits else (1..9).toSet() - digits)
                    }
                    // Clearing a placement restores automatic candidates in this cell AND peers.
                    grid = calculateAllCandidates(grid)
                }
                return true
            }
            clearMatch != null -> {
                // Undo a clear: restore the previous value
                val row = clearMatch.groupValues[1].toInt() - 1
                val col = clearMatch.groupValues[2].toInt() - 1
                val value = clearMatch.groupValues[3].toInt()
                val cellIndex = row * 9 + col

                val cell = grid.getCell(cellIndex)
                if (!cell.isGiven) {
                    grid = grid.withCellValue(cellIndex, value)
                    grid = removeCandidateFromPeers(grid, cellIndex, value)
                }
                return true
            }
            eliminationMatch != null -> {
                // Undo an elimination: toggle the user elimination back (restore candidate)
                val row = eliminationMatch.groupValues[1].toInt() - 1
                val col = eliminationMatch.groupValues[2].toInt() - 1
                val candidatesStr = eliminationMatch.groupValues[3]
                val cellIndex = row * 9 + col
                
                val cell = grid.getCell(cellIndex)
                if (!cell.isGiven && !cell.isSolved) {
                    // Parse the candidates (could be single or comma-separated)
                    val candidates = candidatesStr.split(",").map { it.toInt() }
                    for (candidate in candidates) {
                        // Toggle the elimination off (restore the candidate)
                        grid = grid.toggleUserElimination(cellIndex, candidate)
                    }
                }
                return true
            }
            addCandidateMatch != null -> {
                // Undo adding a candidate: remove it
                val row = addCandidateMatch.groupValues[1].toInt() - 1
                val col = addCandidateMatch.groupValues[2].toInt() - 1
                val candidate = addCandidateMatch.groupValues[3].toInt()
                val cellIndex = row * 9 + col
                
                val cell = grid.getCell(cellIndex)
                if (!cell.isGiven && !cell.isSolved) {
                    // Toggle the candidate off (remove it)
                    grid = grid.toggleUserElimination(cellIndex, candidate)
                }
                return true
            }
            else -> {
                println("JS: Unknown action format: $action")
                return false
            }
        }
    }
    
    /**
     * Get the current action stack for saving.
     */
    fun getActionStack(): List<String> = actionStack.toList()
    
    /**
     * Set the action stack (used when restoring a saved game).
     */
    fun setActionStack(actions: List<String>) {
        actionStack.clear()
        actionStack.addAll(actions)
    }
    
    /**
     * Clear the action stack (e.g., when starting a new puzzle).
     */
    fun clearActionStack() {
        actionStack.clear()
    }
    
    // ===== HTTP helpers =====
    
    private suspend fun apiGet(endpoint: String): String = apiRequest(endpoint, "GET")

    private suspend fun apiRequest(endpoint: String, method: String, body: String? = null, abort: dynamic = null): String {
        val controller = abort ?: js("new AbortController()")
        // Slightly longer than the backend's 20s solver timeout
        var timedOut = false
        val timeout = window.setTimeout({
            timedOut = true
            controller.abort()
        }, requestTimeoutMs)
        val init = js("({})")
        init.method = method
        init.signal = controller.signal
        if (body != null) {
            init.headers = js("({'Content-Type': 'application/json'})")
            init.body = body
        }
        try {
            val response = window.fetch("$apiBaseUrl$endpoint", init.unsafeCast<RequestInit>()).await()
            if (!response.ok) throw HttpFailure(response.status.toInt(), endpoint)
            return response.text().await()
        } catch (e: Throwable) {
            throw if (timedOut) TimedOut(endpoint) else e
        } finally {
            window.clearTimeout(timeout)
            // A caller-supplied controller may be reused for follow-up requests
            if (abort == null) controller.abort()
        }
    }

    private suspend fun apiPost(endpoint: String, body: Any, abort: dynamic = null): String {
        val bodyJson = when (body) {
            is LoadPuzzleRequest -> json.encodeToString(body)
            is SetCellRequest -> json.encodeToString(body)
            is SolveRequest -> json.encodeToString(body)
            is SolveFromPuzzleRequest -> json.encodeToString(body)
            is FindTechniquesRequest -> json.encodeToString(body)
            is FindTechniquesFromPuzzleRequest -> json.encodeToString(body)
            is ApplyTechniqueRequest -> json.encodeToString(body)
            is GradePuzzleRequest -> json.encodeToString(body)
            else -> throw IllegalArgumentException("Unknown request type")
        }
        
        return apiRequest(endpoint, "POST", bodyJson, abort)
    }
    

    // ===== Local fallback helpers =====
    
    private fun calculateAllCandidates(grid: SudokuGrid): SudokuGrid {
        var result = grid
        for (cellIndex in 0 until 81) {
            val cell = result.getCell(cellIndex)
            if (!cell.isSolved) {
                val validCandidates = calculateCandidates(result, cellIndex)
                // Update auto-calculated candidates while preserving user eliminations
                result = result.withCellCandidates(cellIndex, validCandidates)
            }
        }
        return result
    }
    
    /**
     * Remove a candidate from all peer cells (same row, column, box).
     * This preserves manual eliminations the user has made.
     */
    private fun removeCandidateFromPeers(grid: SudokuGrid, cellIndex: Int, value: Int): SudokuGrid {
        val row = cellIndex / 9
        val col = cellIndex % 9
        val boxStartRow = (row / 3) * 3
        val boxStartCol = (col / 3) * 3
        
        var result = grid
        
        // Remove from row
        for (c in 0 until 9) {
            val peerIndex = row * 9 + c
            if (peerIndex != cellIndex) {
                val peerCell = result.getCell(peerIndex)
                if (!peerCell.isSolved && value in peerCell.candidates) {
                    result = result.withCellCandidates(peerIndex, peerCell.candidates - value)
                }
            }
        }
        
        // Remove from column
        for (r in 0 until 9) {
            val peerIndex = r * 9 + col
            if (peerIndex != cellIndex) {
                val peerCell = result.getCell(peerIndex)
                if (!peerCell.isSolved && value in peerCell.candidates) {
                    result = result.withCellCandidates(peerIndex, peerCell.candidates - value)
                }
            }
        }
        
        // Remove from box
        for (r in boxStartRow until boxStartRow + 3) {
            for (c in boxStartCol until boxStartCol + 3) {
                val peerIndex = r * 9 + c
                if (peerIndex != cellIndex) {
                    val peerCell = result.getCell(peerIndex)
                    if (!peerCell.isSolved && value in peerCell.candidates) {
                        result = result.withCellCandidates(peerIndex, peerCell.candidates - value)
                    }
                }
            }
        }
        
        return result
    }
    
    private fun calculateCandidates(grid: SudokuGrid, cellIndex: Int): Set<Int> {
        val row = cellIndex / 9
        val col = cellIndex % 9
        val box = (row / 3) * 3 + (col / 3)
        
        val usedValues = mutableSetOf<Int>()
        
        // Check row
        for (c in 0 until 9) {
            grid.getCell(row * 9 + c).value?.let { usedValues.add(it) }
        }
        
        // Check column
        for (r in 0 until 9) {
            grid.getCell(r * 9 + col).value?.let { usedValues.add(it) }
        }
        
        // Check box
        val boxStartRow = (box / 3) * 3
        val boxStartCol = (box % 3) * 3
        for (r in boxStartRow until boxStartRow + 3) {
            for (c in boxStartCol until boxStartCol + 3) {
                grid.getCell(r * 9 + c).value?.let { usedValues.add(it) }
            }
        }
        
        return (1..9).filter { it !in usedValues }.toSet()
    }
    
    private fun bruteForceSolve(grid: SudokuGrid): SudokuGrid? {
        if (!grid.isValid) return null
        val emptyCell = (0 until 81).find { !grid.getCell(it).isSolved }
            ?: return grid
        
        val candidates = grid.getCell(emptyCell).candidates
        for (value in candidates) {
            val newGrid = grid.withCellValue(emptyCell, value)
            val withCandidates = calculateAllCandidates(newGrid)
            
            val isValid = (0 until 81).all { cellIndex ->
                val cell = withCandidates.getCell(cellIndex)
                cell.isSolved || cell.candidates.isNotEmpty()
            }
            
            if (isValid) {
                val solution = bruteForceSolve(withCandidates)
                if (solution != null) return solution
            }
        }
        
        return null
    }
    
    // ===== DTO conversion =====
    
    private fun sudokuGridToDto(grid: SudokuGrid): GridDto {
        return GridDto(
            cells = grid.cells.map { cell ->
                CellDto(
                    index = cell.index,
                    value = cell.value,
                    // Use displayCandidates (candidates - userEliminations) for API calls
                    // This ensures the API sees what the user sees
                    candidates = cell.displayCandidates,
                    isGiven = cell.isGiven
                )
            },
            isComplete = grid.isComplete,
            isValid = grid.isValid
        )
    }
    
    private fun gridDtoToSudokuGrid(dto: GridDto): SudokuGrid {
        val cells = dto.cells.map { cellDto ->
            // Preserve user eliminations from current grid when updating from API
            val existingCell = if (cellDto.index < grid.cells.size) grid.getCell(cellDto.index) else null
            val userEliminations = existingCell?.userEliminations ?: emptySet()
            
            if (cellDto.value != null) {
                SudokuCell.solved(cellDto.index, cellDto.value, cellDto.isGiven)
            } else {
                SudokuCell(
                    index = cellDto.index,
                    value = null,
                    candidates = cellDto.candidates,
                    userEliminations = userEliminations,  // Preserve user eliminations
                    isGiven = false
                )
            }
        }
        return SudokuGrid(cells)
    }
}

// ===== API DTOs (matching backend) =====

@Serializable
data class CellDto(
    val index: Int,
    val value: Int? = null,
    val candidates: Set<Int> = (1..9).toSet(),
    val isGiven: Boolean = false
)

@Serializable
data class GridDto(
    val cells: List<CellDto>,
    val isComplete: Boolean = false,
    val isValid: Boolean = true
)

@Serializable
data class LoadPuzzleRequest(val puzzle: String)

@Serializable
data class LoadPuzzleResponse(
    val success: Boolean,
    val grid: GridDto? = null,
    val error: String? = null
)

@Serializable
data class SetCellRequest(
    val grid: GridDto,
    val cellIndex: Int,
    val value: Int?
)

@Serializable
data class SetCellResponse(
    val success: Boolean,
    val grid: GridDto? = null,
    val error: String? = null
)

@Serializable
data class SolveRequest(val grid: GridDto)

@Serializable
data class SolveResponse(
    val success: Boolean,
    val grid: GridDto? = null,
    val hasSolution: Boolean = false,
    val error: String? = null
)

@Serializable
data class SolveFromPuzzleRequest(val puzzle: String)

@Serializable
data class SolveFromPuzzleResponse(
    val success: Boolean,
    val solution: String? = null,
    val hasSolution: Boolean = false,
    val error: String? = null
)

@Serializable
data class EliminationDto(
    val digit: Int,
    val cells: List<Int>
)

@Serializable
data class SolvedCellDto(
    val cell: Int,
    val digit: Int
)

/**
 * Represents a candidate location (row, col, candidate digit)
 */
@Serializable
data class CandidateLocationDto(
    val row: Int,
    val col: Int,
    val candidate: Int  // 1-9
)

/**
 * Represents a line connecting two candidates (for chain visualizations)
 */
@Serializable
data class LineDto(
    val from: CandidateLocationDto,
    val to: CandidateLocationDto,
    val curveX: Double? = null,
    val curveY: Double? = null,
    val isStrongLink: Boolean = false,
    val lineType: String? = null
)

/**
 * Represents a group of candidates to highlight together
 */
@Serializable
data class GroupDto(
    val candidates: List<CandidateLocationDto>,
    val groupType: String? = null,
    val colourIndex: Int = 0
)

/**
 * Represents a region (row, column, or box) to highlight
 */
@Serializable
data class ColouredRegionDto(
    val type: String,  // "row", "column", "box"
    val index: Int,    // 0-8 for row/column, 0-8 for box
    val colourType: String  // "primary", "secondary", "warning", etc.
)

/**
 * Represents a cell to highlight with a specific colour
 */
@Serializable
data class ColouredCellDto(
    val cellIndex: Int,
    val colourType: String  // "primary", "secondary", "warning", "target", etc.
)

/**
 * Represents a candidate to highlight with a specific colour
 */
@Serializable
data class ColouredCandidateDto(
    val row: Int,
    val col: Int,
    val candidate: Int,  // 1-9
    val colourType: String  // "target" (green), "elimination" (red/strikethrough), etc.
)

/**
 * Represents a single step in a technique explanation
 */
@Serializable
data class ExplanationStepDto(
    val stepNumber: Int,
    val title: String,
    val description: String,
    val highlightCells: List<Int> = emptyList(),
    val highlightCandidates: List<CandidateLocationDto> = emptyList(),
    val lines: List<LineDto> = emptyList(),
    val groups: List<GroupDto> = emptyList(),
    // New rich highlighting fields
    val regions: List<ColouredRegionDto> = emptyList(),
    val colouredCells: List<ColouredCellDto> = emptyList(),
    val colouredCandidates: List<ColouredCandidateDto> = emptyList()
)

@Serializable
data class TechniqueMatchDto(
    val id: String,
    val techniqueName: String,
    val description: String,
    val eliminations: List<EliminationDto> = emptyList(),
    val solvedCells: List<SolvedCellDto> = emptyList(),
    val highlightCells: List<Int> = emptyList(),
    // New visual data fields
    val lines: List<LineDto> = emptyList(),
    val groups: List<GroupDto> = emptyList(),
    val explanationSteps: List<ExplanationStepDto> = emptyList(),
    val eurekaNotation: String? = null
)

@Serializable
data class FindTechniquesRequest(
    val grid: GridDto,
    val basicOnly: Boolean = false
)

@Serializable
data class FindTechniquesFromPuzzleRequest(
    val puzzle: String,
    val basicOnly: Boolean = false
)

@Serializable
data class FindTechniquesResponse(
    val success: Boolean,
    val techniques: Map<String, List<TechniqueMatchDto>> = emptyMap(),
    val totalMatches: Int = 0,
    val error: String? = null
)

@Serializable
data class ApplyTechniqueRequest(
    val grid: GridDto,
    val techniqueId: String
)

@Serializable
data class ApplyTechniqueResponse(
    val success: Boolean,
    val grid: GridDto? = null,
    val error: String? = null
)

@Serializable
data class GradePuzzleRequest(
    val puzzle: String
)

@Serializable
data class TechniqueCount(
    val technique: String,
    val count: Int,
    val priority: Int  // Difficulty priority (lower = easier)
)

@Serializable
data class GradePuzzleResponse(
    val success: Boolean,
    val solved: Boolean = false,
    val techniques: List<TechniqueCount> = emptyList(),  // Sorted by priority
    val maxDifficulty: Int = 0,  // Highest priority technique needed
    val totalSteps: Int = 0,
    val searchTimeMs: Long = 0,
    val error: String? = null
)

/** The state of the hint search. Only [READY] and [NONE] are answers of the solver. */
enum class HintStatus {
    IDLE, LOADING, READY,
    /** The solver answered, and knows no applicable technique. */
    NONE,
    OFFLINE, TIMEOUT, RATE_LIMITED, BUSY, FAILED,
    /** The board changed or the player left before the answer came. */
    INTERRUPTED,
    /** The board changed since the answer came. */
    STALE;

    /** No answer was ever delivered, so trying again belongs to the same request. */
    val undelivered: Boolean get() = this in setOf(OFFLINE, TIMEOUT, RATE_LIMITED, BUSY, FAILED, INTERRUPTED)
}

/** Joins changes that were made, and are undone, as one step. */
const val STEP_SEPARATOR = "&"

private class HttpFailure(val status: Int, endpoint: String) : Exception("HTTP $status for $endpoint")
private class TimedOut(endpoint: String) : Exception("No answer in time from $endpoint")
private class SearchFailure(reason: String?) : Exception(reason ?: "The search failed")

// Local technique match info
data class TechniqueMatchInfo(
    val id: String,
    val techniqueName: String,
    val description: String,
    val highlightCells: List<Int>,
    val eliminations: List<EliminationDto>,
    val solvedCells: List<SolvedCellDto>,
    // New visual data fields
    val lines: List<LineDto> = emptyList(),
    val groups: List<GroupDto> = emptyList(),
    val explanationSteps: List<ExplanationStepDto> = emptyList(),
    val eurekaNotation: String? = null
) {
    override fun toString() = "$techniqueName: $description"
}
