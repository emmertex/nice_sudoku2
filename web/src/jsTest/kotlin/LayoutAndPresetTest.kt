import domain.*
import i18n.LanguageConfig
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.get
import kotlin.math.abs
import kotlin.test.*

private const val PUZZLE = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
private const val SOLVED = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"

/** Layout decisions, play styles and the accessible board, new in 1.5.0. */
class LayoutAndPresetTest {
    private lateinit var app: SudokuApp

    @BeforeTest fun setup() {
        localStorage.clear()
        document.body!!.innerHTML = "<div id='app'></div>"
        GameStateManager.loadAllGames()
        PuzzleLibrary.puzzleCache.clear()
        DifficultyCategory.entries.filter { it != DifficultyCategory.CUSTOM }
            .forEach { PuzzleLibrary.puzzleCache[it] = listOf(puzzle("${it.name.lowercase()}_1", it)) }
        app = SudokuApp()
    }

    private fun puzzle(id: String, category: DifficultyCategory = DifficultyCategory.EASY) =
        PuzzleDefinition(id = id, puzzleString = PUZZLE, difficulty = 12f, category = category, solution = SOLVED)

    private fun query(selector: String) = document.querySelector(selector) as? HTMLElement
    private fun click(selector: String) = assertNotNull(query(selector), selector).click()
    private fun cell(index: Int) = document.querySelectorAll(".cell").item(index) as HTMLElement
    private fun board() = GameStateManager.loadGame("easy_1")!!.currentState
    private fun preferences() = (0 until localStorage.length).mapNotNull { localStorage.key(it) }
        .filter { !it.endsWith("saved_games") && !it.endsWith("current_game") }.associateWith { localStorage.getItem(it) }

    // ----- Layout -----

    @Test fun hintsGoBesideTheBoardOnlyWhereThatLeavesAUsableBoard() {
        for ((size, auto, sidebar) in listOf(
            Triple(1366.0 to 768.0, true, true), Triple(1920.0 to 1080.0, true, true), Triple(768.0 to 1024.0, false, true),
            Triple(390.0 to 844.0, false, false), Triple(320.0 to 568.0, false, false), Triple(844.0 to 390.0, false, false))) {
            val (width, height) = size
            assertEquals(auto, chooseLayout(width, height, HintPlacement.AUTO).hintSidebar, "auto at $size")
            assertEquals(sidebar, chooseLayout(width, height, HintPlacement.SIDEBAR).hintSidebar, "sidebar at $size")
            assertFalse(chooseLayout(width, height, HintPlacement.BELOW).hintSidebar, "below at $size")
        }
    }

    @Test fun controlsMoveBesideTheBoardOnlyInShortWideWindows() {
        for ((width, height) in listOf(844.0 to 390.0, 568.0 to 320.0, 683.0 to 384.0))
            assertTrue(chooseLayout(width, height, HintPlacement.AUTO).side, "$width x $height")
        for ((width, height) in listOf(390.0 to 844.0, 320.0 to 568.0, 768.0 to 1024.0, 1366.0 to 768.0))
            assertFalse(chooseLayout(width, height, HintPlacement.AUTO).side, "$width x $height")
    }

    @Test fun boardGeometryFillsTheBoardExactly() {
        assertEquals(BoardGeometry.SIZE, BoardGeometry.cellStart(8) + BoardGeometry.CELL + BoardGeometry.PAD)
        for (index in 0..8) // the middle pencil mark sits in the middle of its cell
            assertTrue(abs(BoardGeometry.cellStart(index) + BoardGeometry.CELL / 2 - BoardGeometry.markCentre(index, 1)) <= 1)
    }

    // ----- Play styles -----

    @Test fun firstRunWaitsForAChoiceAndSkipKeepsTheDefaults() {
        assertTrue(GameStateManager.isFirstRun())
        val defaults = app.currentStyle()
        app.firstRun = true
        app.offerPresets()
        assertNotNull(query(".preset-modal"))
        assertNull(app.currentGame, "no clock can run behind the choice")
        click("[data-key='preset-skip']")
        assertEquals(DifficultyCategory.EASY, app.currentGame?.category)
        assertEquals(defaults, app.currentStyle())
        assertEquals(mapOf<String, String?>("nice_sudoku_preset" to "SKIPPED"), preferences().filterKeys { it == "nice_sudoku_preset" })
        assertFalse(GameStateManager.isFirstRun())
    }

    @Test fun anyStoredGameOrPreferenceMarksAReturningPlayer() {
        localStorage.setItem("nice_sudoku_last_seen_version", "v1.4.1")
        assertTrue(GameStateManager.isFirstRun(), "the version alone says nothing about playing")
        localStorage.setItem("nice_sudoku_theme", "LIGHT")
        assertFalse(GameStateManager.isFirstRun())
    }

    @Test fun relaxedStartsABeginnerPuzzleWithAHiddenClockThatStillCounts() {
        app.firstRun = true
        app.offerPresets()
        click("[data-key='preset-relaxed']")
        assertNull(app.currentGame, "choosing a card only shows what it changes")
        click("[data-key='preset-apply']")
        assertEquals(DifficultyCategory.BEGINNER, app.currentGame?.category)
        assertNull(query(".timer"))
        assertTrue(app.trackPlayTime)
        assertNull(query(".candidate:not(.hidden)"))
    }

    @Test fun everyStyleIsStoredAndSurvivesARestart() {
        app.startNewGame(puzzle("easy_1"))
        for (preset in Preset.entries) {
            app.requestPreset(preset)
            app.confirmRequest?.let { request -> app.confirmRequest = null; request.onConfirm() }
            assertEquals(preset.style, app.currentStyle())
            assertTrue(styleChanges(app.currentStyle(), preset.style).isEmpty())
            assertEquals(preset.style.candidateMode, GameStateManager.getCandidateMode())
            assertEquals(preset.style.mistakes, GameStateManager.getMistakeDetectionMode())
            assertEquals(preset.style.showTimer, GameStateManager.getShowTimer())
            assertEquals(preset.style.marks, GameStateManager.getMarksDisplay())
            assertEquals(preset.style.guidedHints, GameStateManager.getGuidedHints())
        }
    }

    @Test fun aStyleThatResetsPencilMarksAsksFirstAndCancelChangesNothing() {
        app.startNewGame(puzzle("easy_1"))
        cell(2).click()
        (document.querySelectorAll(".num-btn").item(3) as HTMLElement).click()
        val state = board()
        val style = app.currentStyle()
        val stored = preferences()
        app.offerPresets()
        click("[data-key='preset-classic']")
        click("[data-key='preset-apply']")
        assertEquals("close-btn", document.activeElement?.className, "Cancel has focus")
        click(".confirm-modal .close-btn")
        assertEquals(style, app.currentStyle())
        assertEquals(state, board())
        assertEquals(stored, preferences())

        click("[data-key='preset-apply']")
        click(".confirm-modal .next-btn")
        assertEquals(CandidateMode.MANUAL, app.candidateMode)
        assertEquals(state.take(81), board().take(81), "digits stay")
    }

    @Test fun aPresetDoesNotClearNotesSavedAfterConfirmationOpened() {
        app.startNewGame(puzzle("easy_1"))
        app.togglePencilMark(2, 4, app.gameEngine.getCurrentGrid())
        val style = app.currentStyle()
        app.offerPresets()
        app.requestPreset(Preset.CLASSIC)
        val saved = GameStateManager.loadGame("easy_1")!!
        val newer = saved.copy(currentState = saved.currentState.replaceRange(81 + 18, 81 + 19, "1"),
            lastPlayedTimestamp = saved.lastPlayedTimestamp + 1000)
        GameStateManager.saveGame(newer)
        click(".confirm-modal .next-btn")
        assertEquals(newer, GameStateManager.loadGame("easy_1"))
        assertEquals(newer.currentState, app.currentGame!!.currentState)
        assertEquals(style, app.currentStyle())
        assertFalse(app.showPresets)
    }

    @Test fun sharedPuzzleEndsFirstRunEvenWhenTheChooserWasAlreadyOpen() {
        app.firstRun = true
        app.offerPresets()
        assertTrue(app.importGameFromString(PUZZLE, fromUrl = true))
        assertFalse(app.firstRun)
        assertFalse(app.showPresets)
        val id = app.currentGame!!.puzzleId
        app.offerPresets()
        app.dismissPresets()
        assertEquals(id, app.currentGame!!.puzzleId)
        assertNull(GameStateManager.getPreset())
    }

    // ----- Accessible board -----

    @Test fun cellsAreNamedAndOnlyOneIsATabStop() {
        app.startNewGame(puzzle("easy_1"))
        assertEquals(9, document.querySelectorAll("[role='grid'] > [role='row']").length)
        assertEquals(1, document.querySelectorAll(".cell[tabindex='0']").length)
        assertEquals("true", cell(0).getAttribute("aria-readonly"))
        assertEquals("false", cell(2).getAttribute("aria-readonly"))
        cell(2).click()
        assertSame(cell(2), query(".cell[tabindex='0']"))
        assertEquals("true", cell(2).getAttribute("aria-selected"))
    }

    @Test fun focusFollowsTheBoardThroughARender() {
        app.startNewGame(puzzle("easy_1"))
        cell(2).click()
        cell(2).focus()
        app.render()
        assertSame(cell(2), document.activeElement)
    }

    @Test fun pausedBoardHoldsNoValues() {
        app.startNewGame(puzzle("easy_1"))
        app.showHints = true
        app.pauseGame()
        val grid = assertNotNull(query(".sudoku-grid"))
        assertEquals("", grid.textContent!!.trim())
        assertEquals("true", grid.getAttribute("aria-hidden"))
        assertNull(query(".cell[aria-label]"))
        assertEquals("resume", document.activeElement?.getAttribute("data-key"))
        assertNull(query(".hint-close-btn"))
        app.resumeGame()
        assertNotNull(query(".hint-close-btn"))
    }

    @Test fun aMessageLeavesTheBoardInPlace() {
        app.startNewGame(puzzle("easy_1"))
        val first = cell(0)
        app.showToast("x")
        assertSame(first, cell(0))
    }
}
