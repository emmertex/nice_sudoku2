package domain

import kotlinx.serialization.Serializable

/**
 * When true, the field was non-empty on Sudoku Coach import and must stay read-only in the UI.
 */
@Serializable
data class MetadataImportLocks(
    val title: Boolean = false,
    val author: Boolean = false,
    val authorContact: Boolean = false,
    val description: Boolean = false
)

/**
 * Represents a puzzle definition from the puzzle library
 */
@Serializable
data class PuzzleDefinition(
    val id: String,           // Unique identifier (puzzleId from JSON)
    val puzzleString: String, // 81-char puzzle string (givens)
    val difficulty: Float,    // Difficulty rating from solver
    val category: DifficultyCategory = DifficultyCategory.EASY,  // Default for backwards compatibility
    val solution: String? = null,  // 81-char solution string (pre-computed)
    val quality: Float? = null,    // Quality rating (0-10)
    val techniques: Map<String, Int>? = null,  // Techniques used: name -> count
    val title: String = "",        // Optional title (for training puzzles)
    val url: String = "",          // Optional URL (for training puzzles)
    val author: String = "",       // Optional author name
    val authorContact: String = "",  // Optional author contact (URL or email)
    val description: String = "",   // Optional puzzle description
    val metadataImportLocks: MetadataImportLocks = MetadataImportLocks()
)

enum class DifficultyCategory(val displayName: String) {
    BEGINNER("Beginner"),
    EASY("Easy"),
    MEDIUM("Medium"),
    TOUGH("Tough"),
    HARD("Hard"),
    EXPERT("Expert"),
    DIABOLICAL("Diabolical"),
    CUSTOM("Custom");
    
    companion object {
        /**
         * Determine the appropriate category based on difficulty value.
         * Used for displaying saved games when the original category might not exist.
         */
        fun fromDifficulty(difficulty: Float): DifficultyCategory {
            return when {
                difficulty < 10f -> BEGINNER
                difficulty < 18f -> EASY
                difficulty < 25f -> MEDIUM
                difficulty < 40f -> TOUGH
                difficulty < 60f -> HARD
                difficulty < 80f -> EXPERT
                else -> DIABOLICAL
            }
        }
    }
}

/**
 * Get localized display name for this category
 */
fun DifficultyCategory.getLocalizedDisplayName(): String {
    return when (this) {
        DifficultyCategory.BEGINNER -> i18n.LanguageConfig.getString("domain.difficulty.beginner")
        DifficultyCategory.EASY -> i18n.LanguageConfig.getString("domain.difficulty.easy")
        DifficultyCategory.MEDIUM -> i18n.LanguageConfig.getString("domain.difficulty.medium")
        DifficultyCategory.TOUGH -> i18n.LanguageConfig.getString("domain.difficulty.tough")
        DifficultyCategory.HARD -> i18n.LanguageConfig.getString("domain.difficulty.hard")
        DifficultyCategory.EXPERT -> i18n.LanguageConfig.getString("domain.difficulty.expert")
        DifficultyCategory.DIABOLICAL -> i18n.LanguageConfig.getString("domain.difficulty.diabolical")
        DifficultyCategory.CUSTOM -> i18n.LanguageConfig.getString("domain.difficulty.custom")
    }
}

/**
 * Represents a saved game state
 * 
 * The storage format uses USER ELIMINATIONS rather than shown notes.
 * This ensures user eliminations are never lost when auto-calculated candidates change.
 * 
 * Storage: 81 values + 729 eliminations (1 = user eliminated, 0 = not eliminated)
 * Display: displayCandidates = auto-calculated candidates - userEliminations
 */
@Serializable
data class SavedGameState(
    val puzzleId: String,
    val puzzleString: String,        // Original 81-char puzzle
    val currentState: String,        // 810-char state (81 values + 729 user eliminations)
    val solution: String?,           // 81-char solution (from background solver)
    val category: DifficultyCategory = DifficultyCategory.EASY,  // Default for backwards compatibility
    val difficulty: Float,
    val elapsedTimeMs: Long,         // Time spent on puzzle
    val mistakeCount: Int,           // Number of mistakes made
    val hintCount: Int = 0,          // Number of hints used
    val isCompleted: Boolean,
    val lastPlayedTimestamp: Long,
    val actionStack: List<String> = emptyList(),  // Eureka notation actions for undo (e.g., "R1C5=7", "R3C8<>4")
    // Puzzle metadata
    val title: String = "",          // Optional puzzle title
    val author: String = "",         // Optional author name
    val authorContact: String = "",  // Optional author contact (URL or email)
    val description: String = "",    // Optional puzzle description
    val metadataImportLocks: MetadataImportLocks = MetadataImportLocks(),
    /** True once moves were made with time tracking off, so elapsedTimeMs is not a full solve time. */
    val timeUntracked: Boolean = false,
    // Added in 1.6.0. Version 1.5 ignores these, and drops them if it saves the game again.
    /** For a daily challenge, the library puzzle whose board it uses; otherwise empty. */
    val boardId: String = "",
    /** Goes up by one with every confirmed restart. Together with puzzleId it identifies a result. */
    val attempt: Int = 0,
    /** True once this attempt has had its one result, or can have none: solving the board again adds nothing. */
    val counted: Boolean = false,
    /** Whether every digit so far was checked for mistakes. Null if an earlier version may have placed some. */
    val mistakesChecked: Boolean? = null,
    /** Whether the board came with work already done. Null for games from earlier versions, which did not note it. */
    val importedProgress: Boolean? = null,
    /** A result that could not be stored yet, kept here until it can. */
    val unstoredResult: GameResult? = null
) {
    companion object {
        /**
         * Parse a 810-char state string into values and user eliminations.
         * 
         * First 81 chars: cell values (1-9 for solved, 0 for empty)
         * Next 729 chars: user eliminations (9 chars per cell, 1 = eliminated by user, 0 = not eliminated)
         * 
         * @return Pair of (values array, user eliminations array)
         */
        fun parseStateString(state: String): Pair<IntArray, Array<Set<Int>>> {
            val values = IntArray(81)
            val userEliminations = Array<Set<Int>>(81) { emptySet() }
            
            if (state.length >= 81) {
                // Parse values
                for (i in 0 until 81) {
                    values[i] = state[i].digitToIntOrNull() ?: 0
                }
                
                // Parse user eliminations if present
                if (state.length >= 810) {
                    for (cell in 0 until 81) {
                        val eliminationSet = mutableSetOf<Int>()
                        for (n in 0 until 9) {
                            val idx = 81 + cell * 9 + n
                            if (state[idx] == '1') {
                                // 1 = user eliminated this candidate
                                eliminationSet.add(n + 1)
                            }
                        }
                        userEliminations[cell] = eliminationSet
                    }
                }
            }
            
            return Pair(values, userEliminations)
        }
        
        /**
         * Parse a 810-char state string from the OLD format (notes shown) and convert to eliminations.
         * This is used for importing shared puzzles where 1 = note shown.
         * 
         * @return Pair of (values array, user eliminations array) with inverted notes
         */
        fun parseStateStringFromNotesFormat(state: String): Pair<IntArray, Array<Set<Int>>> {
            val values = IntArray(81)
            val userEliminations = Array<Set<Int>>(81) { emptySet() }
            
            if (state.length >= 81) {
                // Parse values
                for (i in 0 until 81) {
                    values[i] = state[i].digitToIntOrNull() ?: 0
                }
                
                // Parse notes and invert to eliminations
                if (state.length >= 810) {
                    for (cell in 0 until 81) {
                        val eliminationSet = mutableSetOf<Int>()
                        for (n in 0 until 9) {
                            val idx = 81 + cell * 9 + n
                            // In notes format: 1 = shown, 0 = hidden
                            // We want eliminations: 1 = eliminated (hidden), 0 = not eliminated (can be shown)
                            // So we invert: if note is 0 (hidden), elimination is 1 (eliminated)
                            if (state[idx] == '0') {
                                eliminationSet.add(n + 1)
                            }
                        }
                        userEliminations[cell] = eliminationSet
                    }
                }
            }
            
            return Pair(values, userEliminations)
        }
        
        /**
         * Create a 810-char state string from grid using USER ELIMINATIONS format.
         * Format: 81 chars for cell values + 729 chars for user eliminations (9 per cell)
         * 
         * Each cell has 9 characters representing candidates 1-9:
         * - '1' = user has eliminated this candidate
         * - '0' = user has not eliminated this candidate (can be shown if auto-calc allows)
         */
        fun createStateString(grid: SudokuGrid): String {
            val sb = StringBuilder(810)
            
            // First 81 chars: values (1-9 for solved cells, 0 for empty)
            for (i in 0 until 81) {
                val cell = grid.getCell(i)
                sb.append(if (cell.isSolved) cell.value else 0)
            }
            
            // Next 729 chars: user eliminations (1 = eliminated, 0 = not eliminated)
            for (i in 0 until 81) {
                val cell = grid.getCell(i)
                for (n in 1..9) {
                    // Save user eliminations - 1 if user eliminated, 0 if not
                    sb.append(if (n in cell.userEliminations && !cell.isSolved) '1' else '0')
                }
            }
            
            return sb.toString()
        }
        
        /**
         * Create a 810-char state string in the NOTES format for export/sharing.
         * Format: 81 chars for cell values + 729 chars for displayed notes (9 per cell)
         *
         * Each cell has 9 characters representing candidates 1-9:
         * - '1' = note is displayed (candidate - userElimination)
         * - '0' = note is not displayed
         *
         * This format is compatible with other Sudoku apps for sharing.
         */
        fun createStateStringForExport(grid: SudokuGrid): String {
            val sb = StringBuilder(810)

            // First 81 chars: values (1-9 for solved cells, 0 for empty)
            for (i in 0 until 81) {
                val cell = grid.getCell(i)
                sb.append(if (cell.isSolved) cell.value else 0)
            }

            // Next 729 chars: displayed notes (1 = shown, 0 = hidden)
            // displayCandidates = candidates - userEliminations
            for (i in 0 until 81) {
                val cell = grid.getCell(i)
                for (n in 1..9) {
                    // Export the displayed candidates (what user sees)
                    sb.append(if (n in cell.displayCandidates && !cell.isSolved) '1' else '0')
                }
            }

            return sb.toString()
        }

        /**
         * Create a 891-char state string in the USER ELIMINATIONS format for export/sharing.
         * Format: 81 chars for cell values + 729 chars for user eliminations + 81 chars for original puzzle
         *
         * Each cell has 9 characters representing candidates 1-9:
         * - '1' = user has eliminated this candidate
         * - '0' = user has not eliminated this candidate
         *
         * The last 81 chars are the original puzzle string.
         * This format preserves user eliminations and the original puzzle for complete state restoration.
         */
        fun createStateStringFor891Export(grid: SudokuGrid, originalPuzzle: String): String {
            val sb = StringBuilder(891)

            // First 81 chars: values (1-9 for solved cells, 0 for empty)
            for (i in 0 until 81) {
                val cell = grid.getCell(i)
                sb.append(if (cell.isSolved) cell.value else 0)
            }

            // Next 729 chars: user eliminations (1 = eliminated, 0 = not eliminated)
            for (i in 0 until 81) {
                val cell = grid.getCell(i)
                for (n in 1..9) {
                    // Save user eliminations - 1 if user eliminated, 0 if not
                    sb.append(if (n in cell.userEliminations && !cell.isSolved) '1' else '0')
                }
            }

            // Last 81 chars: original puzzle
            sb.append(originalPuzzle)

            return sb.toString()
        }

        /**
         * Parse an import state string that can be 81, 810, or 891 characters.
         * Returns Triple of (values, userEliminations, originalPuzzle)
         * For 81-char strings: originalPuzzle will be the same as values string
         * For 810-char strings: userEliminations will be empty (no eliminations data)
         * For 891-char strings: all three components are present
         *
         * @return Triple of (values array, user eliminations array, original puzzle string) or null if invalid
         */
        fun parseImportStateString(state: String): Triple<IntArray, Array<Set<Int>>, String>? {
            val length = state.length
            if (length != 81 && length != 729 && length != 810 && length != 891) return null

            val values = IntArray(81)
            val userEliminations = Array<Set<Int>>(81) { emptySet() }
            var originalPuzzle = ""

            when (length) {
                729 -> {
                    // Notes-only: no cell values in the string; 1 = pencil mark shown, 0 = hidden.
                    // Convert to user eliminations (same as parseStateStringFromNotesFormat).
                    // If exactly one pencil mark is shown, treat that digit as the current cell value.
                    for (cell in 0 until 81) {
                        val shown = mutableListOf<Int>()
                        val eliminationSet = mutableSetOf<Int>()
                        for (n in 0 until 9) {
                            val idx = cell * 9 + n
                            when (state[idx]) {
                                '1' -> shown.add(n + 1)
                                '0' -> eliminationSet.add(n + 1)
                                else -> return null
                            }
                        }
                        userEliminations[cell] = eliminationSet
                        values[cell] = if (shown.size == 1) shown.single() else 0
                    }
                    originalPuzzle = "0".repeat(81)
                }
                81 -> {
                    for (i in 0 until 81) {
                        values[i] = state[i].digitToIntOrNull() ?: return null
                    }
                    originalPuzzle = state
                }
                810 -> {
                    for (i in 0 until 81) {
                        values[i] = state[i].digitToIntOrNull() ?: return null
                    }
                    val idxStart = 81
                    for (cell in 0 until 81) {
                        val eliminationSet = mutableSetOf<Int>()
                        for (n in 0 until 9) {
                            val idx = idxStart + cell * 9 + n
                            when (state[idx]) {
                                '1' -> eliminationSet.add(n + 1)
                                '0' -> {}
                                else -> return null
                            }
                        }
                        userEliminations[cell] = eliminationSet
                    }
                    originalPuzzle = values.joinToString("") { it.toString() }
                }
                891 -> {
                    for (i in 0 until 81) {
                        values[i] = state[i].digitToIntOrNull() ?: return null
                    }
                    val idxStart = 81
                    for (cell in 0 until 81) {
                        val eliminationSet = mutableSetOf<Int>()
                        for (n in 0 until 9) {
                            val idx = idxStart + cell * 9 + n
                            when (state[idx]) {
                                '1' -> eliminationSet.add(n + 1)
                                '0' -> {}
                                else -> return null
                            }
                        }
                        userEliminations[cell] = eliminationSet
                    }
                    originalPuzzle = state.substring(810, 891)
                }
                else -> return null
            }

            return Triple(values, userEliminations, originalPuzzle)
        }
    }
}

/**
 * Summary of a saved game for display in list
 */
@Serializable
data class GameSummary(
    val puzzleId: String,
    val category: DifficultyCategory = DifficultyCategory.EASY,  // Default for backwards compatibility
    val difficulty: Float,
    val elapsedTimeMs: Long,
    val mistakeCount: Int,
    val hintCount: Int = 0,      // Number of hints used
    val isCompleted: Boolean,
    val progressPercent: Int,    // 0-100
    val lastPlayedTimestamp: Long,
    val title: String = "",
    val author: String = "",
    val authorContact: String = "",
    val description: String = "",
    val timeUntracked: Boolean = false
)

