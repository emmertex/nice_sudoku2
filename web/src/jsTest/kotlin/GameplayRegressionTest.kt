import domain.*
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLTextAreaElement
import kotlin.js.Promise
import kotlin.test.*

private const val PUZZLE = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
private const val SOLVED = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
private const val SAVES = "nice_sudoku_saved_games"

/** Drives the real app and DOM in a browser, with a hand-cranked clock and cleared storage. */
class GameplayRegressionTest {
    private lateinit var app: SudokuApp
    private var now = 1_000_000L

    @BeforeTest fun setup() {
        localStorage.clear()
        document.body!!.innerHTML = "<div id='app'></div>"
        GameStateManager.loadAllGames()
        PuzzleLibrary.puzzleCache.clear()
        // Every category is "loaded", so nothing in these tests reaches the network.
        DifficultyCategory.entries.filter { it != DifficultyCategory.CUSTOM }
            .forEach { library(it, emptyList()) }
        app = newApp()
    }

    private fun newApp() = SudokuApp().also { it.clock = { now } }

    private fun library(category: DifficultyCategory, ids: List<String>) {
        PuzzleLibrary.puzzleCache[category] = ids.map { puzzle(it, category) }
    }

    private fun puzzle(id: String, category: DifficultyCategory = DifficultyCategory.EASY, givens: String = PUZZLE) =
        PuzzleDefinition(id = id, puzzleString = givens, difficulty = 12f, category = category, solution = SOLVED)

    /** A puzzle whose only empty cells are the first [count] of row 1. */
    private fun almostSolved(id: String, count: Int = 1, category: DifficultyCategory = DifficultyCategory.EASY) =
        puzzle(id, category, "0".repeat(count) + SOLVED.drop(count))

    private fun value(cell: Int) = app.gameEngine.getCurrentGrid().getCell(cell).value
    private fun marks(cell: Int) = app.gameEngine.getCurrentGrid().getCell(cell).displayCandidates
    private fun saved(id: String) = GameStateManager.loadGame(id)
    private fun query(selector: String) = document.querySelector(selector) as? HTMLElement
    private fun clickCell(cell: Int) = (document.querySelectorAll(".cell").item(cell) as HTMLElement).click()
    private fun clickNumber(num: Int) = (document.querySelectorAll(".num-btn").item(num - 1) as HTMLElement).click()
    private fun clickButton(selector: String) = assertNotNull(query(selector), selector).click()
    private fun press(key: String, ctrl: Boolean = false) =
        KeyboardHandler.handleKeyPress(app, key, ctrl, false, false, false, app.gameEngine.getCurrentGrid(), null)

    private fun assertCleanTransientState() {
        assertNull(app.selectedCell)
        assertTrue(app.selectedNumbers1.isEmpty())
        assertFalse(app.isNotesMode)
        assertFalse(app.showHints || app.showExplanation || app.isLoadingHints)
        assertEquals(0, app.selectedHintIndex)
        assertEquals(0, app.explanationStepIndex)
        assertNull(app.expandedHintIndex)
        assertNull(app.highlightedNodeCell ?: app.highlightedNodeCandidate ?: app.highlightedLinkIndex)
        assertTrue(app.gameEngine.getHints().isEmpty())
        assertFalse(app.showCompletionModal)
        assertNull(document.querySelector(".hint-sidebar, .hint-card, .highlight-primary, .hint-cover-area"))
    }

    private fun polluteTransientState() {
        app.selectedCell = 2
        app.selectedNumbers1.addAll(listOf(2, 4))
        app.isNotesMode = true
        app.showHints = true
        app.showExplanation = true
        app.isLoadingHints = true
        app.selectedHintIndex = 3
        app.explanationStepIndex = 2
        app.expandedHintIndex = 1
        app.highlightedNodeCell = 5
        app.highlightedNodeCandidate = 4
        app.highlightedLinkIndex = 1
        app.showCompletionModal = true
    }

    // ----- Input -----

    @Test fun cellFirstEntryDoesNotCarryTheNumberToTheNextCell() {
        app.startNewGame(puzzle("easy_1"))
        clickCell(2)
        clickNumber(4)
        assertEquals(4, value(2))
        assertTrue(app.selectedNumbers1.isEmpty())
        clickCell(3)
        assertNull(value(3), "Selecting another cell must not place the previous number")
        assertEquals(3, app.selectedCell)
        assertEquals(0, app.currentGame!!.mistakeCount)
    }

    @Test fun numberFirstEntryRepeatsUntilDeselected() {
        app.startNewGame(puzzle("easy_1"))
        clickNumber(6)
        assertNotNull(query(".num-btn.primary[aria-pressed='true']"))
        clickCell(3)
        clickCell(16 + 45)
        assertEquals(6, value(3))
        assertEquals(setOf(6), app.selectedNumbers1.toSet())
        clickNumber(6)
        assertTrue(app.selectedNumbers1.isEmpty())
        clickNumber(8)
        press("Escape")
        assertTrue(app.selectedNumbers1.isEmpty())
        clickCell(5)
        assertNull(value(5))
    }

    @Test fun keepingTheNumberSelectedIsOptIn() {
        app.startNewGame(puzzle("easy_1"))
        app.keepNumberSelected = true
        clickCell(2)
        clickNumber(4)
        assertEquals(setOf(4), app.selectedNumbers1.toSet())
        assertFalse(GameStateManager.getKeepNumberSelected())
        GameStateManager.setKeepNumberSelected(true)
        assertTrue(newApp().keepNumberSelected)
    }

    @Test fun keyboardAndPointerEntryLeaveTheSameState() {
        fun play(enter: (Int) -> Unit): List<Any?> {
            localStorage.clear()
            app = newApp()
            app.startNewGame(puzzle("easy_1"))
            clickCell(2); enter(4)
            clickCell(3); enter(2)
            app.isNotesMode = true
            clickCell(5); enter(8)
            return listOf(SavedGameState.createStateString(app.gameEngine.getCurrentGrid()),
                app.gameEngine.getActionStack(), app.selectedCell, app.selectedNumbers1.toSet(),
                app.currentGame!!.mistakeCount)
        }
        assertEquals(play { clickNumber(it) }, play { press("$it") })
    }

    @Test fun aNumberIsReleasedOnceAllNineArePlaced() {
        app.startNewGame(almostSolved("easy_1", 2))
        clickNumber(5)
        clickCell(0)
        assertEquals(5, value(0))
        assertTrue(app.selectedNumbers1.isEmpty())
    }

    @Test fun pencilMarksToggleInBothWorkflowsAndUndo() {
        app.startNewGame(puzzle("easy_1"))
        app.isNotesMode = true
        clickCell(2)
        clickNumber(1)
        assertFalse(1 in marks(2))
        assertTrue(app.selectedNumbers1.isEmpty())
        clickNumber(1)
        assertTrue(1 in marks(2))
        press("Escape")
        clickNumber(2)
        clickCell(2)
        clickCell(3)
        assertFalse(2 in marks(2) || 2 in marks(3))
        app.handleUndo()
        assertTrue(2 in marks(3))
        assertFalse(2 in marks(2))
        assertEquals(setOf(2), app.selectedNumbers1.toSet(), "Undo leaves the active number alone")
        press("Escape")
        clickCell(2)
        press("1", ctrl = true)
        assertFalse(1 in marks(2))
    }

    @Test fun multiSelectNotesStillClearSelectedAndOtherMarks() {
        app.startNewGame(puzzle("easy_1"))
        clickButton(".multi-notes-btn")
        clickNumber(1); clickNumber(2)
        assertEquals(setOf(1, 2), app.selectedNumbers1.toSet())
        val before = marks(2)
        clickCell(2)
        assertEquals(before - setOf(1, 2), marks(2))
        app.handleUndo()
        assertEquals(before, marks(2))
        clickButton(".clr-oth-btn")
        clickCell(2)
        assertEquals(before intersect setOf(1, 2), marks(2))
        assertNull(value(2))
    }

    @Test fun erasingClearsOnlyTheSelectedCell() {
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(4)
        clickButton(".erase-btn")
        assertNull(value(2))
        app.handleUndo()
        assertEquals(4, value(2))
        app.handleUndo()
        assertNull(value(2))
    }

    // ----- Transitions -----

    @Test fun nextGameStartsWithNothingSelected() {
        library(DifficultyCategory.EASY, listOf("easy_1", "easy_2"))
        app.startNewGame(almostSolved("easy_1"))
        clickNumber(5)
        clickCell(0)
        assertTrue(app.showCompletionModal)
        clickButton(".completion-modal .next-btn")
        assertEquals("easy_2", app.currentGame!!.puzzleId)
        assertCleanTransientState()
        clickCell(2)
        assertNull(value(2))
        assertEquals(0, app.currentGame!!.mistakeCount)
        assertTrue(saved("easy_1")!!.isCompleted)
    }

    @Test fun everyWayOfChangingTheBoardClearsTransientState() {
        val transitions = mapOf<String, () -> Unit>(
            "new" to { app.startNewGame(puzzle("easy_2")) },
            "resume" to { app.resumeGame(saved("easy_1")!!) },
            "import" to { assertTrue(app.importGameFromString(PUZZLE)) },
            "shared link" to { assertTrue(app.importGameFromString(PUZZLE, fromUrl = true)) },
            "restart" to { app.requestRestart(app.currentGame!!.puzzleId, openAfter = false)
                app.confirmRequest?.onConfirm?.invoke() },
            "delete" to { app.deleteSavedGame(app.currentGame!!.puzzleId); app.render() }
        )
        for ((name, change) in transitions) {
            localStorage.clear()
            app = newApp()
            app.startNewGame(puzzle("easy_1"))
            app.startNewGame(puzzle("easy_0"))
            polluteTransientState()
            try { change(); assertCleanTransientState() } catch (e: Throwable) { throw AssertionError("$name: ${e.message}") }
        }
    }

    @Test fun switchingPuzzlesKeepsPreferencesAndPlayMode() {
        app.startNewGame(puzzle("easy_1"))
        app.playMode = PlayMode.MULTI_SELECT_NOTES
        app.multiSelectAction = MultiSelectAction.CLEAR_OTHER
        app.highlightMode = HighlightMode.RCB_ALL
        app.startNewGame(puzzle("easy_2"))
        assertEquals(PlayMode.MULTI_SELECT_NOTES, app.playMode)
        assertEquals(MultiSelectAction.CLEAR_OTHER, app.multiSelectAction)
        assertEquals(HighlightMode.RCB_ALL, app.highlightMode)
    }

    @Test fun lateHintResponseCannotReachTheNextPuzzle(): Promise<Unit> {
        val original = window.asDynamic().fetch
        var respond: ((dynamic) -> Unit)? = null
        window.asDynamic().fetch = { _: dynamic, _: dynamic -> Promise<dynamic> { done, _ -> respond = done } }
        app.gameEngine.onLoadingStateChanged = { app.isLoadingHints = it; app.render() }
        app.gameEngine.onHintsReady = { app.render() }
        app.startNewGame(puzzle("easy_1"))
        app.toggleHints()
        assertEquals(1, app.currentGame!!.hintCount)
        return wait(20).then {
            app.startNewGame(puzzle("easy_2"))
            assertCleanTransientState()
            val response = js("({ok:true, status:200})")
            response.text = { Promise.resolve("""{"success":true,"techniques":{"NAKED_SINGLE":[{"id":"x","techniqueName":"Naked Single","description":"","solvedCells":[{"cell":2,"digit":4}]}]}}""") }
            assertNotNull(respond, "the hint request was sent")(response)
            wait(40)
        }.then { it }.then {
            window.asDynamic().fetch = original
            assertCleanTransientState()
            assertEquals(0, app.currentGame!!.hintCount)
        }
    }

    private fun wait(ms: Int): Promise<Unit> = Promise { done, _ -> window.setTimeout({ done(Unit) }, ms) }

    // ----- Persistence -----

    @Test fun startupResumesTheLastUnfinishedGame() {
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(4)
        now += 5000
        app.saveCurrentState()
        app = newApp()
        app.openInitialGame()
        assertEquals("easy_1", app.currentGame!!.puzzleId)
        assertEquals(4, value(2))
        assertEquals(5000L, app.elapsedPlayTime())
        assertTrue(app.gameEngine.canUndo())
    }

    @Test fun startupNeverPicksAPuzzleThatHasASave() {
        library(DifficultyCategory.EASY, listOf("easy_1", "easy_2", "easy_3"))
        for (id in listOf("easy_1", "easy_3")) {
            app.startNewGame(puzzle(id))
            clickCell(2); clickNumber(4)
        }
        GameStateManager.setCurrentGameId(null)
        val before = listOf(saved("easy_1"), saved("easy_3"))
        repeat(20) {
            GameStateManager.deleteGame("easy_2")
            GameStateManager.setCurrentGameId(null)
            app = newApp()
            app.openInitialGame()
            assertEquals("easy_2", app.currentGame!!.puzzleId)
        }
        assertEquals(before, listOf(saved("easy_1"), saved("easy_3")))
    }

    @Test fun startupOpensTheBrowserWhenEverythingIsStarted() {
        library(DifficultyCategory.EASY, listOf("easy_1"))
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(4)
        GameStateManager.setCurrentGameId(null)
        val before = localStorage.getItem(SAVES)
        app = newApp()
        app.openInitialGame()
        assertEquals(AppScreen.PUZZLE_BROWSER, app.currentScreen)
        assertNull(app.currentGame)
        assertEquals(before, localStorage.getItem(SAVES))
        assertNotNull(query(".game-item .resume-btn"), "The unfinished game is offered")
        app.returnToGame()
        assertEquals(AppScreen.GAME, app.currentScreen, "Leaving the browser must not bounce back to it")
    }

    @Test fun playingAStartedPuzzleContinuesIt() {
        library(DifficultyCategory.EASY, listOf("easy_1"))
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(4)
        now += 9000
        app.prepareLeaveGameScreen()
        app.currentScreen = AppScreen.PUZZLE_BROWSER
        app.render()
        val before = saved("easy_1")!!
        clickButton(".puzzle-item .play-btn")
        assertEquals(before, saved("easy_1"))
        assertEquals(4, value(2))
        assertEquals(9000L, app.elapsedPlayTime())
    }

    @Test fun switchingBanksTimeAndKeepsEverythingElse() {
        app.startNewGame(puzzle("easy_1"))
        app.isNotesMode = true
        clickCell(3); clickNumber(6)
        app.isNotesMode = false
        clickCell(2); clickNumber(1)
        app.saveCurrentState(newHint = true)
        now += 7000
        app.startNewGame(puzzle("easy_2"))
        now += 60_000
        val first = saved("easy_1")!!
        assertEquals(7000L, first.elapsedTimeMs)
        assertEquals(2, first.mistakeCount)
        assertEquals(1, first.hintCount)
        app.resumeGame(first)
        assertEquals(1, value(2))
        assertFalse(6 in marks(3))
        app.handleUndo(); app.handleUndo()
        assertNull(value(2))
        assertTrue(6 in marks(3))
    }

    @Test fun nextGameOffersAChoiceWhenACategoryIsFullyStarted() {
        library(DifficultyCategory.EASY, listOf("easy_1", "easy_2"))
        library(DifficultyCategory.TOUGH, listOf("tough_1"))
        app.startNewGame(puzzle("easy_2"))
        clickCell(2); clickNumber(4)
        val unfinished = saved("easy_2")!!
        app.startNewGame(almostSolved("easy_1"))
        clickCell(0); clickNumber(5)
        clickButton(".completion-modal .next-btn")
        val offer = assertNotNull(app.nextGameOffer)
        assertFalse(offer.allCompleted)
        assertEquals("easy_2", offer.resumable?.puzzleId)
        assertEquals("tough_1", offer.suggestion?.id)
        assertEquals(unfinished.currentState, saved("easy_2")!!.currentState)
        clickButton(".next-game-modal .next-btn")
        assertEquals("easy_2", app.currentGame!!.puzzleId)
        assertEquals(4, value(2))
    }

    @Test fun nextGameHandlesFullyCompletedAndCustomCategories() {
        library(DifficultyCategory.DIABOLICAL, listOf("diabolical_1"))
        library(DifficultyCategory.EXPERT, listOf("expert_1"))
        app.startNewGame(almostSolved("diabolical_1", category = DifficultyCategory.DIABOLICAL))
        clickCell(0); clickNumber(5)
        clickButton(".completion-modal .next-btn")
        assertTrue(app.nextGameOffer!!.allCompleted)
        assertNull(app.nextGameOffer!!.resumable)
        assertEquals("expert_1", app.nextGameOffer!!.suggestion?.id)

        app = newApp()
        assertTrue(app.importGameFromString("0" + SOLVED.drop(1)))
        clickCell(0); clickNumber(5)
        clickButton(".completion-modal .next-btn")
        assertEquals(DifficultyCategory.CUSTOM, app.nextGameOffer!!.category)
        assertEquals("expert_1", app.nextGameOffer!!.suggestion?.id)
    }

    @Test fun suggestedCategoriesGoHarderFirst() {
        assertEquals(listOf(DifficultyCategory.EXPERT, DifficultyCategory.DIABOLICAL, DifficultyCategory.TOUGH,
            DifficultyCategory.MEDIUM, DifficultyCategory.EASY, DifficultyCategory.BEGINNER),
            categoriesToTryAfter(DifficultyCategory.HARD))
        assertEquals(DifficultyCategory.EASY, categoriesToTryAfter(DifficultyCategory.CUSTOM).first())
        assertEquals(7, categoriesToTryAfter(DifficultyCategory.CUSTOM).toSet().size)
    }

    @Test fun restartNeedsConfirmationAndCancelChangesNothing() {
        library(DifficultyCategory.EASY, listOf("easy_1"))
        app.startNewGame(almostSolved("easy_1"))
        now += 4000
        clickCell(0); clickNumber(5)
        app.showCompletionModal = false
        app.hideCompletedPuzzles = false
        app.currentScreen = AppScreen.PUZZLE_BROWSER
        app.render()
        val before = localStorage.getItem(SAVES)
        clickButton(".puzzle-item .play-btn")
        assertNotNull(query(".confirm-modal[role='dialog']"))
        assertTrue((document.activeElement as HTMLElement).classList.contains("close-btn"), "Cancel has the focus")
        clickButton(".confirm-modal .close-btn")
        assertEquals(before, localStorage.getItem(SAVES))
        assertNull(app.confirmRequest)

        clickButton(".puzzle-item .play-btn")
        clickButton(".confirm-modal .next-btn")
        assertEquals("easy_1", app.currentGame!!.puzzleId)
        assertNull(value(0))
        val restarted = saved("easy_1")!!
        assertFalse(restarted.isCompleted)
        assertEquals(0L, restarted.elapsedTimeMs)
    }

    @Test fun deletingAnImportRequiresConfirmationAndCancelKeepsBothRecords() {
        assertTrue(app.importGameFromString(PUZZLE))
        val id = app.currentGame!!.puzzleId
        app.currentScreen = AppScreen.PUZZLE_BROWSER
        app.selectedCategory = DifficultyCategory.CUSTOM
        app.render()
        clickButton(".game-item .delete-btn")
        clickButton(".confirm-modal .close-btn")
        assertNotNull(saved(id))
        assertTrue(GameStateManager.loadCustomPuzzles().any { it.id == id })
        clickButton(".puzzle-item .delete-btn")
        assertNotNull(saved(id))
        clickButton(".confirm-modal .next-btn")
        assertNull(saved(id))
        assertFalse(GameStateManager.loadCustomPuzzles().any { it.id == id })
        assertNull(app.currentGame)
    }

    @Test fun deletedGamesStayDeleted(): Promise<Unit> {
        assertTrue(app.importGameFromString(PUZZLE))
        val id = app.currentGame!!.puzzleId
        // The background solution check is still pending here.
        app.deleteSavedGame(id)
        app.saveCurrentState(passive = true)
        return wait(30).then {
            assertNull(saved(id))
            assertNull(GameStateManager.getCurrentGameId())
        }
    }

    @Test fun leavingAStaleTabDoesNotReplaceNewerProgress() {
        app.startNewGame(puzzle("easy_1"))
        val newer = saved("easy_1")!!.copy(mistakeCount = 3, lastPlayedTimestamp = Long.MAX_VALUE)
        GameStateManager.saveGame(newer)
        app.saveCurrentState(passive = true)
        assertEquals(newer, saved("easy_1"))
        app.pauseGame()
        assertEquals(newer, saved("easy_1"))
        app.resumeGame()
        assertEquals(3, app.currentGame!!.mistakeCount, "Resuming picks up the newer save")
    }

    @Test fun aMoveInAStaleTabShowsTheNewerProgressInsteadOfReplacingIt() {
        app.startNewGame(puzzle("easy_1"))
        app.trackPlayTime = false // so the tab is never paused
        val newer = saved("easy_1")!!.copy(currentState = SOLVED + "0".repeat(729), isCompleted = true,
            elapsedTimeMs = 77_000, lastPlayedTimestamp = Long.MAX_VALUE)
        GameStateManager.saveGame(newer)
        clickCell(2); clickNumber(4)
        assertEquals(newer, saved("easy_1"))
        assertTrue(app.currentGame!!.isCompleted)
        assertEquals(6, value(3))
    }

    @Test fun changingCandidateModeInAStaleTabKeepsNewerProgress() {
        app.startNewGame(puzzle("easy_1"))
        app.pauseGame()
        val played = PUZZLE.take(2) + "4" + PUZZLE.drop(3)
        GameStateManager.saveGame(saved("easy_1")!!.copy(currentState = played + "0".repeat(729),
            elapsedTimeMs = 88_000, lastPlayedTimestamp = Long.MAX_VALUE))
        app.resetPencilMarks()
        assertEquals(4, value(2))
        assertEquals(88_000L, saved("easy_1")!!.elapsedTimeMs)
    }

    @Test fun editingDetailsInAStaleTabDoesNotMakeItsBoardCurrent() {
        app.startNewGame(puzzle("easy_1"))
        app.pauseGame()
        val newer = saved("easy_1")!!.copy(mistakeCount = 3, lastPlayedTimestamp = Long.MAX_VALUE)
        GameStateManager.saveGame(newer)
        app.savePuzzleBrowserMetadata("easy_1", "Renamed", "", "", "")
        assertEquals("Renamed", app.currentGame!!.title)
        app.resumeGame()
        assertEquals(3, app.currentGame!!.mistakeCount)
        assertEquals(newer.copy(title = "Renamed"), saved("easy_1"))
    }

    @Test fun openingHintsOnAnOutdatedBoardLeavesTheHintButtonUsable(): Promise<Unit> {
        app.gameEngine.onLoadingStateChanged = { app.isLoadingHints = it }
        app.startNewGame(puzzle("easy_1"))
        GameStateManager.saveGame(saved("easy_1")!!.copy(mistakeCount = 3, lastPlayedTimestamp = Long.MAX_VALUE))
        app.toggleHints()
        assertEquals(3, app.currentGame!!.mistakeCount)
        return wait(50).then { assertFalse(app.isLoadingHints) }
    }

    @Test fun restartConfirmationCannotDiscardProgressSavedWhileItWasOpen() {
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(4)
        app.requestRestart("easy_1", openAfter = true)
        val newer = saved("easy_1")!!.copy(currentState = SOLVED + "0".repeat(729),
            isCompleted = true, lastPlayedTimestamp = 4_000_000_000_000L)
        GameStateManager.saveGame(newer)
        clickButton(".confirm-modal .next-btn")
        assertNull(app.confirmRequest)
        assertEquals(newer, saved("easy_1"))
        assertTrue(app.currentGame!!.isCompleted)
        assertEquals(6, value(3))
    }

    @Test fun restartWorksAfterTheDeviceClockIsSetBack() {
        val future = 4_000_000_000_000L
        app.startNewGame(almostSolved("easy_1"))
        clickCell(0); clickNumber(5)
        val ahead = saved("easy_1")!!.copy(lastPlayedTimestamp = future)
        GameStateManager.saveGame(ahead)
        app.resumeGame(ahead)
        app.requestRestart("easy_1", openAfter = true)
        app.confirmRequest!!.onConfirm()
        assertNull(value(0))
        assertFalse(app.currentGame!!.isCompleted)
        val resetStamp = saved("easy_1")!!.lastPlayedTimestamp
        clickCell(0); clickNumber(5)
        assertTrue(saved("easy_1")!!.lastPlayedTimestamp > resetStamp)
        assertTrue(saved("easy_1")!!.isCompleted)
    }

    @Test fun browsingAFullyCompletedCategoryShowsItsPuzzles() {
        library(DifficultyCategory.EASY, listOf("easy_1"))
        app.startNewGame(almostSolved("easy_1"))
        clickCell(0); clickNumber(5)
        clickButton(".completion-modal .next-btn")
        (document.querySelectorAll(".next-game-modal .next-btn").let { it.item(it.length - 1) } as HTMLElement).click()
        assertEquals(1, document.querySelectorAll(".puzzle-item").length)
        assertTrue(GameStateManager.getHideCompleted(), "The preference itself is unchanged")
    }

    @Test fun reopeningTheActivePuzzleKeepsMovesThatCouldNotBeSaved() {
        app.startNewGame(puzzle("easy_1"))
        val stored = saved("easy_1")!!.copy(lastPlayedTimestamp = 1)
        clickCell(2); clickNumber(4)
        GameStateManager.saveGame(stored) // what storage would still hold had that write failed
        app.startNewGame(puzzle("easy_1"))
        assertEquals(4, value(2))
        GameStateManager.deleteGame("easy_1") // or had none succeeded
        app.startNewGame(puzzle("easy_1"))
        assertEquals(4, value(2))
    }

    @Test fun aLateLibraryDoesNotPullThePlayerOutOfAMenu() {
        library(DifficultyCategory.EASY, listOf("easy_1"))
        app.currentScreen = AppScreen.SETTINGS
        app.startDefaultGame()
        assertEquals(AppScreen.SETTINGS, app.currentScreen)
        assertNull(app.currentGame)
        app.returnToGame()
        assertEquals("easy_1", app.currentGame!!.puzzleId)
    }

    @Test fun messagesShowOnEveryScreenAndSurviveStartup() {
        app.startNewGame(puzzle("easy_1"))
        app = newApp()
        app.showToast("Broken link")
        app.openInitialGame()
        assertEquals("Broken link", query(".toast")?.textContent)
        for (screen in AppScreen.entries) {
            app.currentScreen = screen
            app.render()
            assertEquals(1, document.querySelectorAll(".toast[role='status']").length, screen.name)
        }
        app.currentScreen = AppScreen.GAME
        app.startNewGame(puzzle("easy_2"))
        assertNull(query(".toast"), "A message about the previous puzzle goes with it")
    }

    @Test fun legacySavesLoadWithDefaults() {
        val legacy = """{"easy_1":{"puzzleId":"easy_1","puzzleString":"$PUZZLE","currentState":"$SOLVED${"0".repeat(729)}",""" +
            """"solution":"$SOLVED","difficulty":12.0,"elapsedTimeMs":61000,"mistakeCount":2,"isCompleted":true,"lastPlayedTimestamp":5},""" +
            """"easy_2":{"puzzleId":"easy_2","puzzleString":"$PUZZLE","currentState":"$PUZZLE${"0".repeat(729)}",""" +
            """"solution":null,"difficulty":12.0,"elapsedTimeMs":3000,"mistakeCount":0,"isCompleted":false,"lastPlayedTimestamp":6,"actionStack":["R1C3=4;1,2,4"]}}"""
        localStorage.setItem(SAVES, legacy)
        assertEquals(61000L, saved("easy_1")!!.elapsedTimeMs)
        assertFalse(saved("easy_1")!!.timeUntracked)
        app.resumeGame(saved("easy_1")!!)
        assertEquals("1m 1s", app.displayedPlayTime())
        app.resumeGame(saved("easy_2")!!)
        assertTrue(app.gameEngine.canUndo())
        assertEquals(3000L, app.elapsedPlayTime())
        // A saved game from this version still has every field the previous version requires.
        val written = Json.encodeToString(saved("easy_1")!!)
        for (field in listOf("puzzleId", "puzzleString", "currentState", "solution", "difficulty", "elapsedTimeMs",
            "mistakeCount", "isCompleted", "lastPlayedTimestamp")) assertTrue("\"$field\"" in written, field)
    }

    @Test fun aSaveHiddenByAReadFailureSurvivesOnceStorageRecovers() {
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(4)
        val good = localStorage.getItem(SAVES)!!
        localStorage.setItem(SAVES, "{broken")
        app = newApp()
        app.startNewGame(puzzle("easy_1"))
        assertEquals("{broken", localStorage.getItem(SAVES))
        localStorage.setItem(SAVES, good)
        clickCell(3); clickNumber(6)
        assertEquals(good, localStorage.getItem(SAVES))
    }

    @Test fun aFailedWriteKeepsTheOldRecordAndWarns() {
        app.startNewGame(puzzle("easy_1"))
        val before = localStorage.getItem(SAVES)
        // Fill the real storage to the last character, so the next, larger save hits the quota
        var filler = ""
        var chunk = 4_000_000
        while (chunk > 0) {
            try {
                localStorage.setItem("filler", filler + "x".repeat(chunk))
                filler += "x".repeat(chunk)
            } catch (e: Throwable) { chunk /= 2 }
        }
        try { clickCell(2); clickNumber(4) } finally { localStorage.removeItem("filler") }
        assertEquals(4, value(2), "Play continues")
        assertEquals(before, localStorage.getItem(SAVES))
        assertNotNull(GameStateManager.storageWarning)
    }

    @Test fun changingCandidateModeKeepsPlacedDigitsAndStatistics() {
        app.startNewGame(puzzle("easy_1"))
        now += 2000
        clickCell(2); clickNumber(4)
        GameStateManager.setCandidateMode(CandidateMode.MANUAL)
        app.candidateMode = CandidateMode.MANUAL
        app.resetPencilMarks()
        assertEquals(4, value(2))
        assertTrue(marks(3).isEmpty())
        assertEquals(2000L, saved("easy_1")!!.elapsedTimeMs)
        app.handleUndo()
        assertNull(value(2))
        assertTrue(marks(2).isEmpty())
    }

    // ----- Completion and timing -----

    private fun complete(id: String = "easy_1") {
        app.startNewGame(almostSolved(id))
        now += 30_000
        clickCell(0); clickNumber(5)
    }

    @Test fun completionFreezesThePersistedTime() {
        complete()
        val final = saved("easy_1")!!
        assertTrue(final.isCompleted)
        assertEquals(30_000L, final.elapsedTimeMs)
        assertTrue(app.showCompletionModal)
        assertNull(app.timerIntervalId)
        assertEquals("30s", query(".completion-stats .stat-value")!!.textContent)

        now += 600_000
        app.render()
        app.pauseGame()
        app.saveCurrentState(passive = true)
        app.saveCurrentState()
        clickButton(".completion-modal .close-btn")
        app.prepareLeaveGameScreen()
        for (screen in AppScreen.entries) { app.currentScreen = screen; app.render() }
        app.returnToGame()
        assertFalse(app.isPaused || app.showCompletionModal)
        assertNull(app.timerIntervalId)
        assertEquals(final, saved("easy_1"))
        assertEquals("30s", app.displayedPlayTime())
    }

    @Test fun viewingACompletedGameLeavesItAlone() {
        complete()
        val final = saved("easy_1")!!
        app = newApp()
        app.trackPlayTime = false
        app.startNewGame(almostSolved("easy_1"))
        now += 60_000
        clickCell(0)
        app.toggleHints()
        app.togglePause()
        app.startNewGame(puzzle("easy_2"))
        assertEquals(final, saved("easy_1"))
        app.trackPlayTime = true
        app.resumeGame(saved("easy_1")!!)
        assertFalse(app.showCompletionModal, "Viewing is not completing")
        assertNull(app.segmentStart)
        assertEquals(final, saved("easy_1"))
    }

    @Test fun undoingTheLastMoveReopensThePuzzle() {
        complete()
        clickButton(".completion-modal .close-btn")
        now += 100_000
        app.handleUndo()
        assertFalse(saved("easy_1")!!.isCompleted)
        assertNotNull(app.timerIntervalId)
        assertEquals(30_000L, app.elapsedPlayTime(), "Looking at the finished board is not play time")
        now += 5_000
        clickCell(0); clickNumber(5)
        assertTrue(app.showCompletionModal)
        assertEquals(35_000L, saved("easy_1")!!.elapsedTimeMs)
        assertEquals(0, saved("easy_1")!!.mistakeCount)
    }

    @Test fun pausedTimeIsExcluded() {
        app.startNewGame(almostSolved("easy_1"))
        now += 10_000
        app.pauseGame()
        now += 500_000
        app.saveCurrentState()
        app.resumeGame()
        now += 5_000
        clickCell(0); clickNumber(5)
        assertEquals(15_000L, saved("easy_1")!!.elapsedTimeMs)
    }

    @Test fun untrackedTimeIsNotReportedAsASolveTime() {
        app.startNewGame(almostSolved("easy_1", 2))
        now += 10_000
        clickCell(0); clickNumber(5)
        app.saveCurrentState(passive = true)
        app.trackPlayTime = false
        app.segmentStart = null
        now += 90_000
        clickCell(1); clickNumber(3)
        val final = saved("easy_1")!!
        assertTrue(final.isCompleted && final.timeUntracked)
        assertEquals(10_000L, final.elapsedTimeMs, "Earlier tracked time is kept, not zeroed")
        assertEquals("Not tracked", query(".completion-stats .stat-value")!!.textContent)
    }

    @Test fun openingAPuzzleWithoutPlayingDoesNotMarkItUntracked() {
        for (mode in CandidateMode.entries) {
            GameStateManager.setCandidateMode(mode)
            app = newApp()
            app.trackPlayTime = false
            app.startNewGame(puzzle("easy_$mode"))
            app.prepareLeaveGameScreen()
            assertFalse(saved("easy_$mode")!!.timeUntracked, mode.name)
        }
    }

    @Test fun importingASolvedBoardCompletesItOnce() {
        assertTrue(app.importGameFromString(SOLVED))
        assertTrue(app.showCompletionModal)
        assertTrue(app.currentGame!!.isCompleted)
    }

    // ----- Mistakes -----

    @Test fun onlyWrongEntriesCountAsMistakes() {
        app.startNewGame(puzzle("easy_1"))
        clickCell(2); clickNumber(9)
        assertEquals(1, app.currentGame!!.mistakeCount)
        app.handleUndo()
        clickNumber(4)
        press("Escape")
        clickNumber(9); clickNumber(9)
        clickButton(".toggle-btn"); clickButton(".toggle-btn")
        app.pauseGame()
        clickNumber(9); clickCell(3); press("9"); press("9", ctrl = true)
        app.resumeGame()
        app.showButtonHelpModal = true
        app.handleCellClick(3, app.gameEngine.getCurrentGrid())
        press("9")
        app.showButtonHelpModal = false
        app.startNewGame(puzzle("easy_2"))
        app.resumeGame(saved("easy_1")!!)
        assertEquals(1, app.currentGame!!.mistakeCount)
        assertEquals(1, saved("easy_1")!!.mistakeCount)
    }

    @Test fun ambiguousImportsNeverCountMistakes(): Promise<Unit> {
        // An empty board has many solutions; any single one is arbitrary.
        assertTrue(app.importGameFromString("0".repeat(81)))
        return wait(30).then {
            assertNull(app.solution)
            for (digit in 1..9) { clickCell(digit - 1); clickNumber(10 - digit) }
            assertEquals(0, app.currentGame!!.mistakeCount)
            // Saves from earlier versions may hold an arbitrary solution.
            GameStateManager.saveGame(app.currentGame!!.copy(solution = SOLVED))
            app.resumeGame(saved(app.currentGame!!.puzzleId)!!)
            assertNull(app.solution)
            wait(30)
        }.then { it }.then {
            assertNull(saved(app.currentGame!!.puzzleId)!!.solution)
        }
    }

    @Test fun customDefinitionsFromEarlierVersionsAreVerifiedAgain(): Promise<Unit> {
        app.startNewGame(puzzle("custom_1", DifficultyCategory.CUSTOM, "0".repeat(81)))
        assertNull(app.solution)
        app.mistakeDetectionMode = MistakeDetectionMode.OFF
        return wait(30).then {
            assertNull(app.solution)
            assertNull(app.toastMessage, "Nothing to announce while mistake detection is off")
        }
    }

    @Test fun jumpingToTheLastHintBeforeAnyArriveSelectsTheFirst() {
        app.startNewGame(puzzle("easy_1"))
        app.showHints = true
        press("PageDown")
        assertEquals(0, app.selectedHintIndex)
    }

    @Test fun verifiedImportsDoCountMistakes(): Promise<Unit> {
        assertTrue(app.importGameFromString(PUZZLE))
        return wait(30).then {
            assertEquals(SOLVED, app.solution)
            assertEquals(SOLVED, saved(app.currentGame!!.puzzleId)!!.solution)
            clickCell(2); clickNumber(9)
            assertEquals(1, app.currentGame!!.mistakeCount)
        }
    }

    @Test fun pastedImportTextSurvivesARender() {
        app.currentScreen = AppScreen.IMPORT_EXPORT
        app.render()
        val field = document.getElementById("import-input") as HTMLTextAreaElement
        field.value = PUZZLE
        field.dispatchEvent(org.w3c.dom.events.Event("input"))
        app.render()
        assertEquals(PUZZLE, (document.getElementById("import-input") as HTMLTextAreaElement).value)
    }
}
