enum class AppScreen {
    GAME,
    PUZZLE_BROWSER,
    IMPORT_EXPORT,
    SETTINGS,
    DAILY,      // The daily challenges in a calendar
    PROGRESS,   // Statistics
    LEARN,      // Technique guide, lessons and exercises
    REVIEW      // Looking back at a finished solve
}

enum class HighlightMode {
    PLACED,      // Cells with matching placed numbers
    RCB_SELECTED, // Rows, Columns, Boxes of selected cell
    RCB_ALL,     // Rows, Columns, Boxes of all matching numbers
    PENCIL       // Matching pencil marks
}

enum class PlayMode {
    PLACE,              // Click number then cell to fill (or toggle pencil mark in notes mode)
    MULTI_SELECT_NOTES  // Select multiple numbers, apply clear action to cells
}

enum class MultiSelectAction {
    CLEAR_SELECTED,  // Clear pencil marks of selected numbers from clicked cell
    CLEAR_OTHER      // Clear pencil marks NOT in selected numbers from clicked cell
}

/** The three ways of entering numbers, as shown on the toolbar. */
enum class EntryMode { PLACE, NOTES, MULTI }

enum class MarksDisplay {
    ALWAYS,       // Pencil marks are always on the board
    WHEN_NEEDED   // Only while taking notes or looking at hints
}

enum class MistakeDetectionMode {
    OFF,         // No mistake detection
    PLACEMENT,   // Only detect wrong number placements
    CANDIDATE    // Detect wrong placements AND wrong candidate removals
}

enum class CandidateMode {
    AUTO,        // Auto-calculate candidates, enable hints and error detection
    MANUAL       // Start with blank pencil marks, disable hints and error detection
}

enum class HintPlacement {
    AUTO,     // Decide from available space (sidebar when there's room, card below otherwise)
    SIDEBAR,  // Always place hints in a right-hand sidebar
    BELOW     // Always place hints in a card below the board
}
