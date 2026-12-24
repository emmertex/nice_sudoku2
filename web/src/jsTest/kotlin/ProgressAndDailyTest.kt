import domain.*
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import kotlin.test.*

private const val SOLVED = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
private const val SAVES = "nice_sudoku_saved_games"

/** Results, daily challenges and bookmarks in the real app and storage, on dates chosen here. */
class ProgressAndDailyTest {
    private lateinit var app: SudokuApp
    private var now = 1_000_000L
    private var date = CivilDate(2026, 12, 24)  // A Thursday: tough_67

    @BeforeTest fun setup() {
        localStorage.clear()
        document.body!!.innerHTML = "<div id='app'></div>"
        GameStateManager.loadAllGames()
        GameStateManager.storageWarning = null
        PuzzleLibrary.puzzleCache.clear()
        for (category in DifficultyCategory.entries) if (category != DifficultyCategory.CUSTOM)
            PuzzleLibrary.puzzleCache[category] = (1..(if (category == DifficultyCategory.EASY) 5 else 200)).map { puzzle("${category.name.lowercase()}_$it", category) }
        app = newApp()
    }

    private fun newApp() = SudokuApp().also { it.clock = { now }; it.today = { date } }

    /** Only the first two cells are empty: 5 and 3. */
    private fun puzzle(id: String, category: DifficultyCategory = DifficultyCategory.EASY) =
        PuzzleDefinition(id = id, puzzleString = "00" + SOLVED.drop(2), difficulty = 12f, category = category, solution = SOLVED)

    private fun query(selector: String) = document.querySelector(selector) as? HTMLElement
    private fun click(selector: String) = assertNotNull(query(selector), selector).click()
    private fun enter(cell: Int, number: Int) {
        app.selectedCell = null
        app.selectedNumbers1.clear()
        app.render()
        (document.querySelectorAll(".cell").item(cell) as HTMLElement).click()
        (document.querySelectorAll(".num-btn").item(number - 1) as HTMLElement).click()
    }
    private fun solve(ms: Long = 30_000) { enter(0, 5); now += ms; enter(1, 3) }
    private fun closeDialog() = click(".completion-modal .close-btn")
    private fun play(id: String, ms: Long = 30_000) {
        app.currentScreen = AppScreen.GAME
        app.startNewGame(puzzle(id))
        solve(ms)
    }
    private fun results() = PlayHistory.load().list.sortedBy { it.id }
    private fun saved(id: String) = GameStateManager.loadGame(id)
    private fun confirmAction() = click(".confirm-modal .next-btn")
    private fun open(screen: AppScreen) { app.openScreen(screen) }

    private fun storeGames(vararg games: SavedGameState) =
        localStorage.setItem(SAVES, Json.encodeToString(games.associateBy { it.puzzleId }))
    private fun finished(id: String, time: Long = 20_000) = SavedGameState(puzzleId = id, puzzleString = "00" + SOLVED.drop(2),
        currentState = SOLVED + "0".repeat(729), solution = SOLVED, category = DifficultyCategory.EASY, difficulty = 12f,
        elapsedTimeMs = time, mistakeCount = 2, isCompleted = true, lastPlayedTimestamp = 77)

    /** Make every write of a key that starts with [prefix] fail like a full storage while [block] runs. */
    private fun withFullStorage(prefix: String, block: () -> Unit) {
        val prototype = js("Storage.prototype")
        val original = prototype.setItem
        js("prototype.setItem = function (key, value) { if (key.indexOf(prefix) === 0) throw new Error('QuotaExceededError'); return original.call(this, key, value) }")
        try { block() } finally { prototype.setItem = original }
    }

    // ----- Recording -----

    @Test fun aCompletionIsRecordedOnceWhateverHappensNext() {
        play("easy_1")
        val result = results().single()
        assertEquals(listOf("easy_1#0", "2026-12-24", 30_000L), listOf(result.id, result.completedOn, result.timeMs))
        assertTrue(result.comparable && result.mistakesChecked)
        app.saveCurrentState()
        app.saveCurrentState(passive = true)
        for (screen in AppScreen.entries) { app.currentScreen = screen; app.render() }
        app.returnToGame()
        app.showCompletionModal = false
        app.handleUndo()
        assertFalse(saved("easy_1")!!.isCompleted)
        enter(1, 3)
        assertTrue(app.showCompletionModal)
        assertNull(query(".personal-best"))
        app = newApp()
        app.resumeGame(saved("easy_1")!!)
        app.handleUndo(); enter(1, 3)
        assertEquals(listOf(result), results())
    }

    @Test fun aConfirmedRestartIsANewAttemptAndKeepsTheOldResult() {
        play("easy_1", 30_000)
        closeDialog()
        app.requestRestart("easy_1", openAfter = true)
        assertEquals(1, results().size)
        confirmAction()
        solve(20_000)
        assertEquals(listOf("easy_1#0" to 30_000L, "easy_1#1" to 20_000L), results().map { it.id to it.timeMs })
        assertEquals(1, summarize(results()).puzzles)
        closeDialog()
        app.deleteSavedGame("easy_1")
        assertEquals(2, results().size)
        play("easy_1", 25_000)
        assertEquals("easy_1#2", results().last().id, "A deleted save does not reuse an attempt")
    }

    @Test fun startingAfreshBeforeFinishingAddsNoResult() {
        app.startNewGame(puzzle("easy_1"))
        enter(0, 5)
        app.requestRestart("easy_1", openAfter = true)
        confirmAction()
        assertTrue(results().isEmpty())
        solve()
        assertEquals(1, results().size)
    }

    @Test fun solvedImportsAreNotResultsAndPlayedImportsStayOutOfTheTimes() {
        assertTrue(app.importGameFromString(SOLVED))
        assertTrue(results().isEmpty())
        app.handleUndo()
        app.showCompletionModal = false
        assertTrue(app.importGameFromString("00" + SOLVED.drop(2)))
        solve()
        val fresh = results().single()
        assertEquals(ResultSource.CUSTOM, fresh.source)
        assertTrue(fresh.comparable)
        closeDialog()
        // The first empty cell already holds its digit: state, notes and givens
        assertTrue(app.importGameFromString("50" + SOLVED.drop(2) + "0".repeat(729) + "00" + SOLVED.drop(2)), "891 characters")
        now += 9_000
        enter(1, 3)
        val played = results().single { it.id != fresh.id }
        assertFalse(played.comparable || played.mistakesChecked)
    }

    @Test fun restartingAnImportWithNoEmptyCellsCannotEarnAResult() {
        assertTrue(app.importGameFromString(SOLVED))
        val id = app.currentGame!!.puzzleId
        closeDialog()
        app.requestRestart(id, openAfter = true)
        confirmAction()
        assertTrue(results().isEmpty())
    }

    @Test fun untrackedAndUncheckedPlayIsSaidToBeSo() {
        app.trackPlayTime = false
        app.mistakeDetectionMode = MistakeDetectionMode.OFF
        play("easy_1")
        val result = results().single()
        assertNull(result.timeMs)
        assertFalse(result.comparable || result.mistakesChecked)
        closeDialog()
        open(AppScreen.PROGRESS)
        click("[data-key=\"source-library\"]")
        assertTrue("not checked" in query(".recent")!!.textContent!! && "Not tracked" in query(".recent")!!.textContent!!)
    }

    // ----- Personal bests -----

    @Test fun onlyAFasterComparableTimeIsCelebrated() {
        play("easy_1", 30_000)
        assertNull(query(".personal-best"), "First")
        play("easy_2", 30_000)
        assertNull(query(".personal-best"), "Tie")
        play("easy_3", 25_000)
        assertEquals("Personal best for Easy: 5s faster!", query(".personal-best")!!.textContent!!.trim())
        play("easy_4", 24_500)
        assertEquals("Personal best for Easy, by less than a second!", query(".personal-best")!!.textContent!!.trim())
        app.render()
        app = newApp()
        app.resumeGame(saved("easy_4")!!)
        assertNull(query(".personal-best"), "Reload")
    }

    @Test fun aHiddenClockStillRecordsButIsNotAnnounced() {
        play("easy_1", 30_000)
        app.showTimer = false
        play("easy_2", 10_000)
        assertEquals(10_000L, results().last().timeMs)
        assertNull(query(".personal-best"))
        assertFalse("10s" in query(".completion-modal")!!.textContent!!)
    }

    // ----- Earlier versions -----

    @Test fun gamesFinishedEarlierAreTakenOverOnceWithoutADate() {
        storeGames(finished("easy_1"), finished("easy_2", time = 0), finished("easy_3").copy(isCompleted = false))
        val before = localStorage.getItem(SAVES)
        repeat(3) { PlayHistory.importFinishedGames() }
        assertEquals(before, localStorage.getItem(SAVES), "Saves stay exactly as they were")
        assertEquals(listOf("easy_1#0", "easy_2#0"), results().map { it.id })
        for (result in results()) { assertNull(result.completedAt); assertNull(result.completedOn); assertFalse(result.mistakesChecked) }
        assertEquals(1, summarize(results()).timed)
        assertEquals(Streak(0, 0), streak(results(), date))
        // Reopening and solving again is not a new attempt; restarting is
        app.resumeGame(saved("easy_1")!!)
        app.handleUndo(); app.gameEngine.setCellValue(1, null); app.saveCurrentState(); enter(1, 3)
        assertEquals(2, results().size)
    }

    @Test fun anInterruptedTakeoverIsFinishedAtTheNextStart() {
        storeGames(finished("easy_1"), finished("easy_2"))
        withFullStorage("nice_sudoku_result_easy_2") { PlayHistory.importFinishedGames() }
        assertEquals(1, results().size)
        assertNull(localStorage.getItem(PlayHistory.STATE_KEY))
        PlayHistory.importFinishedGames()
        assertEquals(2, results().size)
        withFullStorage("nice_sudoku_history_state") { localStorage.removeItem(PlayHistory.STATE_KEY); PlayHistory.importFinishedGames() }
        PlayHistory.importFinishedGames()
        assertEquals(2, results().size)
    }

    @Test fun unreadableSavesPostponeTheTakeover() {
        localStorage.setItem(SAVES, "{broken")
        PlayHistory.importFinishedGames()
        assertNull(localStorage.getItem(PlayHistory.STATE_KEY))
        storeGames(finished("easy_1"))
        PlayHistory.importFinishedGames()
        assertEquals(1, results().size)
    }

    @Test fun theTakeoverDoesNotMakeANewPlayerAReturningOne() {
        PlayHistory.importFinishedGames()
        assertTrue(GameStateManager.isFirstRun())
    }

    // ----- Clearing -----

    @Test fun clearingForgetsResultsOnlyAndNeverTakesThemOverAgain() {
        storeGames(finished("easy_1"))
        PlayHistory.importFinishedGames()
        play("easy_2")
        closeDialog()
        Bookmarks.set("easy_3", true)
        GameStateManager.setShowStreak(true)
        val games = localStorage.getItem(SAVES)
        open(AppScreen.PROGRESS)
        click("[data-key=\"clear-stats\"]")
        click(".confirm-modal .close-btn")
        assertEquals(2, results().size)
        click("[data-key=\"clear-stats\"]")
        confirmAction()
        assertTrue(results().isEmpty())
        PlayHistory.importFinishedGames()
        assertTrue(results().isEmpty(), "Not even at the next start")
        assertEquals(games, localStorage.getItem(SAVES))
        assertTrue(Bookmarks.contains("easy_3") && GameStateManager.getShowStreak())
        app.resumeGame(saved("easy_2")!!)
        app.handleUndo(); enter(1, 3)
        assertTrue(results().isEmpty(), "An old completion does not come back")
        play("easy_4")
        assertEquals(listOf("easy_4#0"), results().map { it.id })
    }

    @Test fun aClearThatWasCutShortIsStillComplete() {
        play("easy_1")
        val key = PlayHistory.RESULT_PREFIX + "easy_1#0"
        val old = localStorage.getItem(key)!!
        assertTrue(PlayHistory.clear())
        localStorage.setItem(key, old)  // As if the tab had closed before removing it, or an old tab wrote it late
        assertTrue(results().isEmpty())
        assertTrue(PlayHistory.load().complete)
    }

    // ----- Storage trouble and several tabs -----

    @Test fun aResultThatDoesNotFitIsStoredLater() {
        withFullStorage("nice_sudoku_result_") { play("easy_1") }
        assertTrue(results().isEmpty())
        assertNotNull(GameStateManager.storageWarning)
        assertTrue(saved("easy_1")!!.isCompleted)
        app = newApp()
        PlayHistory.retryUnstored()
        PlayHistory.retryUnstored()
        assertEquals(30_000L, results().single().timeMs)
        assertNull(saved("easy_1")!!.unstoredResult)
    }

    @Test fun aGameLostAfterItsResultWasStoredIsNotCountedTwice() {
        app.startNewGame(puzzle("easy_1"))
        enter(0, 5)
        now += 30_000
        val before = localStorage.getItem(SAVES)!!
        enter(1, 3)
        localStorage.setItem(SAVES, before)  // As if the tab had been closed between the two writes
        assertEquals(1, results().size)
        assertFalse(saved("easy_1")!!.isCompleted)
        app = newApp()
        app.resumeGame(saved("easy_1")!!)
        enter(1, 3)
        assertEquals(30_000L, results().single().timeMs)
    }

    @Test fun twoTabsFinishingTheSameAttemptGiveOneResult() {
        app.startNewGame(puzzle("easy_1"))
        enter(0, 5)
        val game = saved("easy_1")!!
        now += 30_000
        enter(1, 3)
        val first = results().single()
        val late = resultOf(game.copy(elapsedTimeMs = 5, isCompleted = true), 999, date, 0)
        assertEquals(PlayHistory.Recorded.ALREADY_THERE, PlayHistory.record(late))
        assertEquals(first, results().single())
    }

    @Test fun incompleteRecordsCannotCountOrHideEarlierResults() {
        play("easy_1")
        localStorage.setItem(PlayHistory.RESULT_PREFIX + "easy_2#0", """{"generation":42}""")
        assertEquals(listOf("easy_1#0"), results().map { it.id })
        assertFalse(PlayHistory.load().complete)
    }

    @Test fun clearingLeavesResultsWrittenByAnotherTabAfterTheReset() {
        play("easy_1")
        val prototype = js("Storage.prototype")
        val original = prototype.setItem
        val fresh = resultOf(finished("easy_2"), now, date, 1)
        val anotherTab = { PlayHistory.record(fresh) }
        js("prototype.setItem = function(key, value) { original.call(this, key, value); if (key === 'nice_sudoku_history_state') anotherTab(); }")
        try { assertTrue(PlayHistory.clear()) } finally { prototype.setItem = original }
        assertEquals(listOf(fresh), results())
    }

    @Test fun anUnreadableResultIsKeptAndMentioned() {
        play("easy_1")
        closeDialog()
        localStorage.setItem(PlayHistory.RESULT_PREFIX + "easy_9#0", "{broken")
        assertFalse(PlayHistory.load().complete)
        open(AppScreen.PROGRESS)
        assertNotNull(query(".progress-screen [role=alert]"))
        assertEquals(PlayHistory.Recorded.ALREADY_THERE, PlayHistory.record(results().single().copy(id = "easy_9#0")))
        assertEquals("{broken", localStorage.getItem(PlayHistory.RESULT_PREFIX + "easy_9#0"))
        assertTrue("{broken" in GameStateManager.recoveryData())
    }

    // ----- Daily -----

    @Test fun theDailyGameIsSeparateFromTheLibraryGameWithTheSameBoard() {
        app.startNewGame(puzzle("tough_67", DifficultyCategory.TOUGH))
        enter(0, 5)
        app.openDaily(date)
        val library = localStorage.getItem(SAVES)
        assertTrue(saved("tough_67")!!.currentState.startsWith("504"))
        assertEquals("daily_2026-12-24" to "tough_67", app.currentGame!!.let { it.puzzleId to it.boardId })
        assertNull(app.gameEngine.getCurrentGrid().getCell(0).value, "Nothing is shared")
        solve()
        assertEquals(library, localStorage.getItem(SAVES))
        assertEquals(ResultSource.DAILY, results().single().source)
        assertTrue("Dec 24, 2026" in query(".completion-modal")!!.textContent!!)
        assertEquals(0, solvedInCatalogue(listOf("tough_67"), results(), finishedSaves()))
        assertFalse("daily_2026-12-24" in GameStateManager.loadAllGames())
    }

    @Test fun aChallengeKeepsItsDateAcrossMidnight() {
        app.openDaily(date)
        enter(0, 5)
        val board = query(".cell")
        date = date.plusDays(1)
        app.refreshToday(returned = true)
        assertSame(board, query(".cell"), "The open puzzle is not even redrawn")
        enter(1, 3)
        val result = results().single()
        assertEquals("2026-12-24" to "2026-12-25", result.dailyDate to result.completedOn)
        assertEquals(Streak(0, 0), streak(results(), date))
        closeDialog()
        open(AppScreen.DAILY)
        assertTrue("December 25" in query(".daily-card")!!.textContent!!)
        assertNotNull(query("[data-key=\"day-2026-12-24\"].completed"))
    }

    @Test fun menusFollowTheDateAndTypingIsLeftAlone() {
        open(AppScreen.SETTINGS)
        assertTrue("December 24" in query(".daily-card")!!.textContent!!)
        date = CivilDate(2027, 1, 1)
        app.refreshToday()
        assertTrue("January 1, 2027" in query(".daily-card")!!.textContent!!)
    }

    @Test fun nextGameAfterADailyGoesToTheLibraryNotToTomorrow() {
        app.openDaily(date)
        solve()
        click(".completion-modal .next-btn")
        assertEquals("tough_1", app.currentGame!!.puzzleId)
        assertTrue(saved("daily_2026-12-24")!!.isCompleted)
    }

    @Test fun futureDatesStayClosedAndPastOnesArePractice() {
        app.openDaily(date.plusDays(1))
        assertNull(app.currentGame)
        open(AppScreen.DAILY)
        assertTrue((query("[data-key=\"day-2026-12-25\"]") as HTMLButtonElement).disabled)
        assertTrue("Not available yet" in query("[data-key=\"day-2026-12-25\"]")!!.getAttribute("aria-label")!!)
        click("[data-key=\"day-2026-12-20\"]")
        assertEquals("Practise", query("[data-key=\"daily-play\"]")!!.textContent)
        click("[data-key=\"daily-play\"]")
        assertEquals("daily_2026-12-20", app.currentGame!!.puzzleId)
        enter(0, 5)
        open(AppScreen.DAILY)
        assertNotNull(query("[data-key=\"day-2026-12-20\"].in_progress"))
        assertNotNull(query("[data-key=\"day-2026-12-19\"].missed"))
        assertNotNull(query("[data-key=\"day-2026-12-24\"].today"))
    }

    @Test fun theCalendarIsUsableWithTheKeyboard() {
        open(AppScreen.DAILY)
        fun key(name: String) = assertTrue(app.handleCalendarKey(name, (app.dailySelected ?: date).toString()), name)
        fun selected() = query(".day.selected")!!.getAttribute("data-key")!!.removePrefix("day-")
        assertEquals(1, document.querySelectorAll(".day[tabindex='0']").length)
        for ((name, expected) in listOf("ArrowLeft" to "2026-12-23", "ArrowUp" to "2026-12-16", "Home" to "2026-12-14", "End" to "2026-12-20",
            "ArrowDown" to "2026-12-24", "ArrowRight" to "2026-12-24", "PageUp" to "2026-11-30")) {
            key(name); assertEquals(expected, selected(), name)
            assertEquals("day-$expected", document.activeElement!!.getAttribute("data-key"))
        }
        assertFalse(app.handleCalendarKey("ArrowLeft", null))
    }

    @Test fun theStreakIsShownOnlyOnRequest() {
        app.openDaily(date)
        solve()
        assertNull(query(".streak"))
        closeDialog()
        open(AppScreen.DAILY)
        assertNull(query(".streak"))
        val box = query("[data-key=\"show-streak\"]") as HTMLInputElement
        box.click()
        assertEquals("Current streak: 1 day", query(".streak")!!.textContent)
        assertTrue(GameStateManager.getShowStreak())
        date = date.plusDays(1)
        app.openDaily(date)
        solve()
        assertEquals("Current streak: 2 days", query(".completion-modal .streak")!!.textContent)
    }

    @Test fun aRestartedDailyStaysCompletedAndCountsOneDay() {
        app.openDaily(date)
        solve()
        closeDialog()
        app.requestRestart("daily_2026-12-24", openAfter = true)
        confirmAction()
        open(AppScreen.DAILY)
        assertNotNull(query("[data-key=\"day-2026-12-24\"].completed"))
        app.openDaily(date)
        solve()
        assertEquals(2, results().size)
        assertEquals(Streak(1, 1), streak(results(), date))
    }

    // ----- Bookmarks -----

    @Test fun bookmarksAreIndependentOfGames() {
        play("easy_1")
        closeDialog()
        click(".bookmark-btn")
        assertTrue(Bookmarks.contains("easy_1"))
        app.deleteSavedGame("easy_1")
        assertTrue(Bookmarks.contains("easy_1"))
        play("easy_1")
        closeDialog()
        click(".bookmark-btn")
        assertFalse(Bookmarks.contains("easy_1"))
        assertTrue(saved("easy_1")!!.isCompleted)
    }

    @Test fun aDailyBookmarksItsLibraryPuzzle() {
        app.openDaily(date)
        click(".bookmark-btn")
        assertEquals(setOf("tough_67"), Bookmarks.all())
    }

    @Test fun theFilterListsEveryBookmarkIncludingOnesThatAreGone() {
        listOf("easy_2", "hard_9", "easy_999").forEach { Bookmarks.set(it, true) }
        play("easy_2")
        closeDialog()
        app.hideCompletedPuzzles = true
        open(AppScreen.PUZZLE_BROWSER)
        click("[data-key=\"bookmark-filter\"]")
        assertEquals(3, document.querySelectorAll(".puzzle-list .bookmark-btn").length)
        assertTrue("no longer available" in query(".puzzle-list")!!.textContent!!)
        click("[data-key=\"bookmark-easy_999\"]")
        assertEquals(setOf("easy_2", "hard_9"), Bookmarks.all())
    }

    @Test fun libraryProgressIgnoresFiltersAndDailyCopies() {
        play("easy_1"); closeDialog()
        app.selectedCategory = DifficultyCategory.EASY
        app.hideCompletedPuzzles = true
        open(AppScreen.PUZZLE_BROWSER)
        assertTrue("1 of 5 solved" in query(".category-progress")!!.textContent!!)
        click("[data-key=\"category-next\"]")
        assertEquals("easy_2", app.currentGame!!.puzzleId)
        open(AppScreen.PROGRESS)
        click("[data-key=\"source-library\"]")
        assertTrue("1 of 5 solved" in query(".library-progress")!!.textContent!!)
        PuzzleLibrary.puzzleCache[DifficultyCategory.EASY] = emptyList()
        app.render()
        assertFalse("0 of 0" in query(".library-progress")!!.textContent!!)
    }

    // ----- Compatibility -----

    @Test fun recoveryDataHoldsEverything() {
        app.openDaily(date)
        Bookmarks.set("easy_1", true)
        solve()
        val data = GameStateManager.recoveryData()
        for (key in listOf(SAVES, "nice_sudoku_daily_game_2026-12-24", "nice_sudoku_result_daily_2026-12-24#0", "nice_sudoku_bookmark_easy_1"))
            assertTrue(key in data, key)
    }

    @Test fun movesDoNotTouchTheHistory() {
        play("easy_1"); closeDialog()
        app.startNewGame(puzzle("easy_2"))
        withFullStorage("nice_sudoku_result_") { withFullStorage("nice_sudoku_history") { enter(0, 5); app.handleUndo() } }
        assertNull(GameStateManager.storageWarning)
    }
}
