import domain.*
import domain.learn.PracticeRound
import domain.learn.Reason
import domain.learn.RoundItem
import domain.review.*
import i18n.LanguageConfig
import i18n.preloadLanguages
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLElement
import org.w3c.dom.asList
import kotlin.js.Promise
import kotlin.test.*

private const val GIVENS = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
private const val SOLVED = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"

/** Recording a game in the real app and storage, and looking back at it. */
class SolveReviewTest {
    private lateinit var app: SudokuApp
    private var now = 1_000_000L
    private val json = Json { ignoreUnknownKeys = true }

    @BeforeTest fun setup() {
        localStorage.clear()
        document.body!!.innerHTML = "<div id='app'></div>"
        GameStateManager.loadAllGames()
        GameStateManager.storageWarning = null
        PuzzleLibrary.puzzleCache.clear()
        for (category in DifficultyCategory.entries) if (category != DifficultyCategory.CUSTOM)
            PuzzleLibrary.puzzleCache[category] = (1..3).map { puzzle("${category.name.lowercase()}_$it", category) }
        app = newApp()
    }

    private fun newApp() = SudokuApp().also { it.clock = { now }; it.today = { CivilDate(2026, 12, 25) } }
    private fun puzzle(id: String, category: DifficultyCategory = DifficultyCategory.EASY, givens: String = GIVENS) =
        PuzzleDefinition(id = id, puzzleString = givens, difficulty = 12f, category = category, solution = SOLVED)

    private fun query(selector: String) = document.querySelector(selector) as? HTMLElement
    private fun click(selector: String) = assertNotNull(query(selector), selector).click()
    private fun press(key: String) = click("[data-key='$key']")
    private fun text(selector: String) = query(selector)?.textContent.orEmpty()

    private fun enter(cell: Int, digit: Int, notes: Boolean = false) {
        app.isNotesMode = notes
        app.selectedNumbers1.clear()
        app.selectedCell = cell
        app.handleNumberClick(digit, app.gameEngine.getCurrentGrid())
        app.isNotesMode = false
    }
    private fun erase(cell: Int) { app.selectedCell = cell; app.handleErase(app.gameEngine.getCurrentGrid()) }
    private fun start(id: String = "easy_1", givens: String = GIVENS) {
        app.showCompletionModal = false
        app.currentScreen = AppScreen.GAME
        app.startNewGame(puzzle(id, givens = givens))
    }
    private fun finish() {
        for (cell in 0..80) if (app.gameEngine.getCurrentGrid().getCell(cell).value == null) enter(cell, SOLVED[cell].digitToInt())
        assertTrue(app.isGameCompleted())
    }
    /** Five moves are enough to be kept, and quick. */
    private val nearly = SOLVED.mapIndexed { i, c -> if (i % 17 == 0) '0' else c }.joinToString("")
    private fun solve(id: String) { start(id, nearly); finish() }

    private fun keys(prefix: String) = storedKeys(prefix).sorted()
    private fun reviews() = ReviewStore.load().list
    private fun snapshot() = storedKeys("").sorted().associateWith { localStorage.getItem(it) }
    private fun analyse() {
        val coach = app.review.coach!!
        while (coach.work()) Unit
        app.review.moments = coach.moments
        app.render()
    }
    private fun review(id: String = "easy_1#0") { app.openReview(id); analyse() }

    private fun fails(message: String): dynamic = js("(function () { var e = new Error(message); e.name = message; return e })()")
    /** Writes that [refuse] says no to fail like a full or a blocked storage. */
    private fun withStorage(error: String, refuse: (key: String, value: String) -> Boolean, block: () -> Unit) {
        val prototype = js("Storage.prototype")
        val original = prototype.setItem
        val failure = fails(error)
        js("prototype.setItem = function (key, value) { if (refuse(key, value)) throw failure; return original.call(this, key, value) }")
        try { block() } finally { prototype.setItem = original }
    }
    private fun used() = storedKeys("").sumOf { it.length + localStorage.getItem(it)!!.length }

    // ----- Recording -----

    @Test fun aSolveIsKeptWithEveryKindOfMove() {
        start()
        enter(2, 1); app.handleUndo(); enter(2, 4)
        enter(3, 1, notes = true); enter(3, 2, notes = true)
        enter(3, 2); erase(3)
        app.saveCurrentState(newHint = true)
        assertEquals(1, keys(ReviewStore.RUNNING_PREFIX).size)
        finish()
        assertEquals(emptyList(), keys(ReviewStore.RUNNING_PREFIX))
        val replay = assertNotNull(ReviewStore.find("easy_1#0"))
        assertEquals(SOLVED, replay.end.values)
        assertEquals(GIVENS, replay.start.values)
        assertEquals(listOf(listOf(2 to 1), emptyList(), listOf(2 to 4), emptyList(), listOf(3 to 2), emptyList()), replay.steps.take(6).map { it.placed })
        assertEquals(EventKind.UNDO, replay.steps[1].kind)
        assertEquals(listOf(6 to EventKind.HINT_REQUESTED), replay.hints)
        assertEquals("2026-12-25", replay.timeline.completedOn)
        assertFalse(replay.timeline.partial)
    }

    @Test fun lookingAroundTheBoardIsNotRecorded() {
        start(); enter(2, 4)
        val before = localStorage.getItem(ReviewStore.RUNNING_PREFIX + "easy_1#0")
        app.selectedCell = 40; app.render(); app.pauseGame(); app.resumeGame()
        app.saveCurrentState(passive = true)
        app.saveCurrentState()
        assertEquals(before, localStorage.getItem(ReviewStore.RUNNING_PREFIX + "easy_1#0"))
    }

    @Test fun recordingGoesOnAfterAReload() {
        start(); enter(2, 4)
        app = newApp()
        app.resumeGame(GameStateManager.loadGame("easy_1")!!)
        finish()
        val replay = ReviewStore.find("easy_1#0")!!
        assertFalse(replay.timeline.partial)
        assertEquals(51, replay.steps.size)
    }

    @Test fun aMoveThatNeverReachedTheGameIsDropped() {
        start(); enter(2, 4)
        val saved = localStorage.getItem("nice_sudoku_saved_games")!!
        enter(3, 1)
        localStorage.setItem("nice_sudoku_saved_games", saved)
        app = newApp()
        app.resumeGame(GameStateManager.loadGame("easy_1")!!)
        finish()
        val replay = ReviewStore.find("easy_1#0")!!
        assertFalse(replay.timeline.partial)
        assertTrue(replay.steps.none { 3 to 1 in it.placed })
    }

    @Test fun aGameWithoutItsBeginningSaysSo() {
        start(); enter(2, 4); enter(3, 6)
        ReviewStore.forgetRunning("easy_1")
        finish()
        val timeline = reviews().single()
        assertTrue(timeline.partial)
        review()
        assertTrue(localized("ui.replay.partial") in text(".learn-ask"))
    }

    @Test fun anotherVersionPlayedOnInBetween() {
        start(); enter(2, 4)
        // As 1.8.0 leaves it: the game moved on, the recording did not
        val game = GameStateManager.loadGame("easy_1")!!
        GameStateManager.saveGame(game.copy(currentState = game.currentState.replaceRange(3, 5, "67"), lastPlayedTimestamp = game.lastPlayedTimestamp + 5))
        app = newApp()
        app.resumeGame(GameStateManager.loadGame("easy_1")!!)
        finish()
        assertTrue(reviews().single().partial)
        assertEquals(6, ReviewStore.find("easy_1#0")!!.start.value(3))
    }

    @Test fun solvingTheSameAttemptAgainKeepsTheFirstReview() {
        solve("easy_1")
        val kept = localStorage.getItem(ReviewStore.PREFIX + "easy_1#0")
        app.showCompletionModal = false
        app.handleUndo()
        finish()
        assertEquals(kept, localStorage.getItem(ReviewStore.PREFIX + "easy_1#0"))
        assertEquals(emptyList(), keys(ReviewStore.RUNNING_PREFIX))
    }

    @Test fun aRestartIsAnotherAttemptWithAReviewOfItsOwn() {
        solve("easy_1")
        app.showCompletionModal = false
        app.requestRestart("easy_1", openAfter = true)
        click(".confirm-modal .next-btn")
        finish()
        assertEquals(listOf("easy_1#1", "easy_1#0"), reviews().map { it.id })
        // Even if the results are forgotten and the save deleted, a new attempt does not take the place of an old one
        PlayHistory.clear()
        app.deleteSavedGame("easy_1")
        assertEquals(2, PlayHistory.nextAttempt("easy_1"))
        assertEquals(2, reviews().size)
    }

    @Test fun deletingOrRestartingAnUnfinishedGameDropsItsRecording() {
        start("easy_1"); enter(2, 4)
        start("easy_2"); enter(2, 4)
        app.deleteSavedGame("easy_1")
        assertEquals(listOf(ReviewStore.RUNNING_PREFIX + "easy_2#0"), keys(ReviewStore.RUNNING_PREFIX))
        app.requestRestart("easy_2", openAfter = false)
        click(".confirm-modal .next-btn")
        assertEquals(emptyList(), keys(ReviewStore.RUNNING_PREFIX))
    }

    @Test fun dailyAndImportedGamesKeepTheirIdentity() {
        val date = CivilDate(2026, 12, 25)
        val challenge = DailySchedule.challenge(date)!!
        app.startNewGame(puzzle(challenge.saveId, challenge.category, nearly), boardId = challenge.boardId)
        finish()
        val daily = reviews().single()
        assertEquals(challenge.boardId, daily.boardId)
        assertEquals(localized("ui.daily.gameTitle", "date" to shortDate(date)), puzzleName(daily))
        app.showCompletionModal = false
        // Brought along: a board with work already done
        assertTrue(app.importGameFromString(nearly.replaceRange(0, 1, "5") + "0".repeat(729) + nearly))
        finish()
        val imported = reviews().first()
        assertTrue(imported.partial && imported.id.startsWith("custom_"))
        assertEquals(localized("ui.progress.custom"), puzzleName(imported))
    }

    @Test fun changingTheCandidateModeIsNoMoveOfThePlayer() {
        start(); enter(2, 4); enter(3, 1, notes = true)
        app.applyCandidateMode(CandidateMode.MANUAL)
        app.applyCandidateMode(CandidateMode.AUTO)
        finish()
        assertEquals(2, ReviewStore.find("easy_1#0")!!.steps.count { it.kind == EventKind.NOTES_RESET })
    }

    // ----- The setting -----

    @Test fun nothingIsRecordedWhenItIsOff() {
        solve("easy_1")
        start("easy_2"); enter(2, 4)
        app.openScreen(AppScreen.SETTINGS)
        press("ui.replay.off")
        assertEquals("true", query("[data-key='ui.replay.off']")!!.getAttribute("aria-pressed"))
        assertEquals(emptyList(), keys(ReviewStore.RUNNING_PREFIX))
        assertEquals(1, reviews().size)
        solve("easy_3")
        assertEquals(listOf("easy_1#0"), reviews().map { it.id })
        assertNull(query(".review-solve"))
        app.showCompletionModal = false
        app.openScreen(AppScreen.PROGRESS)
        assertTrue(localized("ui.replay.isOff") in text(".reviews"))
        // Turned on in another tab, this one records again
        localStorage.setItem(ReviewStore.RECORD_KEY, "true")
        app.currentScreen = AppScreen.GAME
        app.resumeGame(GameStateManager.loadGame("easy_2")!!)
        finish()
        assertTrue(reviews().first().let { it.id == "easy_2#0" && it.partial })
    }

    // ----- Limits -----

    @Test fun theLastTenAreKept() {
        for (i in 1..12) { solve("easy_$i"); now += 1000 }
        assertEquals((12 downTo 3).map { "easy_$it#0" }, reviews().map { it.id })
        assertEquals(12, PlayHistory.load().list.size)
        assertEquals(12, GameStateManager.loadAllGames().size)
        for (i in 20..45) { start("easy_$i"); enter(2, 4) }
        assertEquals(ReviewStore.MOST_RUNNING, keys(ReviewStore.RUNNING_PREFIX).size)
    }

    /** As large as a timeline can get: notes made and undone until the limit. */
    private fun large(id: String, savedAt: Long, finished: Boolean = true): String {
        val board = Board.ofState(nearly + "0".repeat(729))!!
        val on = "M0000" + "01"; val off = "M0001" + "00"
        val events = (on + off).repeat(Timeline.MAX_EVENTS / 14)
        return Json.encodeToString(Timeline(1, id, nearly, (0..80).joinToString("") { val c = board.code(it); "0123456789abcdefghijklmnopqrstuv".let { d -> "${d[c / 32]}${d[c % 32]}" } },
            events, cut = true, finish = if (finished) SOLVED else "", savedAt = savedAt))
    }

    @Test fun theSizeIsLimitedAndTheOldestGoFirst() {
        for (i in 1..9) localStorage.setItem(ReviewStore.PREFIX + "old_$i#0", large("old_$i#0", i.toLong()))
        for (i in 1..9) localStorage.setItem(ReviewStore.RUNNING_PREFIX + "run_$i#0", large("run_$i#0", i.toLong(), finished = false))
        solve("easy_1")
        fun size() = (keys(ReviewStore.PREFIX) + keys(ReviewStore.RUNNING_PREFIX)).sumOf { it.length + localStorage.getItem(it)!!.length }
        assertTrue(size() <= ReviewStore.MAX_SIZE, "${size()}")
        assertTrue(size() > ReviewStore.MAX_SIZE - 60_000, "${size()}: no more than needed")
        assertNotNull(ReviewStore.find("easy_1#0"))
        assertNull(localStorage.getItem(ReviewStore.PREFIX + "old_1#0"))
        assertNotNull(GameStateManager.loadGame("easy_1"))
    }

    // ----- Trouble with storage -----

    @Test fun aGameIsSavedInPlaceOfReviews() {
        solve("easy_1"); solve("easy_2")
        start("easy_3"); enter(2, 4)
        // As full as can be. From now on, something has to go for whatever is added
        val capacity = used()
        withStorage("QuotaExceededError", { key, value -> used() - (localStorage.getItem(key)?.let { it.length + key.length } ?: 0) + key.length + value.length > capacity }) {
            for (cell in listOf(3, 5, 6, 7, 8, 10, 11, 15)) enter(cell, SOLVED[cell].digitToInt())
            PracticeLog.save(PracticeRound("s", 0, false, List(10) { RoundItem("naked-single/$it", Reason.NEW) }))
        }
        assertNull(GameStateManager.storageWarning, "nothing the player would miss was lost")
        val saved = GameStateManager.loadGame("easy_3")!!.currentState
        for (cell in listOf(2, 3, 5, 6, 7, 8, 10, 11, 15)) assertEquals(SOLVED[cell], saved[cell])
        assertNotNull(PracticeLog.session())
        assertTrue(reviews().none { it.id == "easy_1#0" }, "the oldest review made room")
        assertEquals(2, PlayHistory.load().list.size)
    }

    @Test fun aBlockedReviewStorageLeavesTheGameAlone() {
        withStorage("SecurityError", { key, _ -> key.startsWith(ReviewStore.RUNNING_PREFIX) || key.startsWith(ReviewStore.PREFIX) }) { solve("easy_1") }
        assertNull(GameStateManager.storageWarning)
        assertTrue(GameStateManager.loadGame("easy_1")!!.isCompleted)
        assertEquals(1, PlayHistory.load().list.size)
        assertNull(query(".review-solve"), "no control that leads nowhere")
        assertNotNull(query(".completion-modal .next-btn"))
    }

    @Test fun aFullStorageThatHoldsNoReviewsStillWarns() {
        start()
        ReviewStore.setEnabled(false)
        withStorage("QuotaExceededError", { key, _ -> key == "nice_sudoku_saved_games" }) { enter(2, 4) }
        assertNotNull(GameStateManager.storageWarning)
    }

    @Test fun damagedAndNewerReviewsAreCountedAndCanBeDeleted() {
        solve("easy_1")
        val good = localStorage.getItem(ReviewStore.PREFIX + "easy_1#0")!!
        localStorage.setItem(ReviewStore.PREFIX + "a#0", "{")
        localStorage.setItem(ReviewStore.PREFIX + "b#0", good.replace("\"version\":1", "\"version\":2").replace("easy_1#0", "b#0"))
        localStorage.setItem(ReviewStore.PREFIX + "c#0", good)  // Under a name that is not its own
        app.showCompletionModal = false
        app.openScreen(AppScreen.PROGRESS)
        assertEquals(1, document.querySelectorAll(".review-entry").length)
        assertTrue(localized("ui.replay.unreadable", "count" to 3) in text(".reviews"))
        press("delete-reviews"); click(".confirm-modal .close-btn")
        assertEquals(4, keys(ReviewStore.PREFIX).size)
        press("delete-reviews"); click(".confirm-modal .next-btn")
        assertEquals(emptyList(), keys(ReviewStore.PREFIX))
        assertTrue(localized("ui.replay.listEmpty") in text(".reviews"))
        assertEquals("reviews", document.activeElement!!.getAttribute("data-key"))
        assertEquals(1, PlayHistory.load().list.size)
        assertTrue(GameStateManager.loadGame("easy_1")!!.isCompleted)
    }

    @Test fun aRecordingOfALaterVersionIsLeftAlone() {
        start(); enter(2, 4)
        val key = ReviewStore.RUNNING_PREFIX + "easy_1#0"
        val newer = localStorage.getItem(key)!!.replace("\"version\":1", "\"version\":2")
        localStorage.setItem(key, newer)
        enter(3, 6)
        assertEquals(newer, localStorage.getItem(key))
        // A damaged one is replaced by one that begins here
        localStorage.setItem(key, newer.dropLast(9))
        enter(5, 8)
        assertTrue(json.decodeFromString<Timeline>(localStorage.getItem(key)!!).partial)
    }

    // ----- Two tabs -----

    @Test fun aLateHintCannotUndoAnotherTabsMoveOrRecreateAFinishedRecording() {
        start(givens = nearly)
        app.saveCurrentState(newHint = true)
        val waiting = app.currentGame!!
        val key = ReviewStore.RUNNING_PREFIX + "easy_1#0"
        enter(0, 5)
        val newer = assertNotNull(localStorage.getItem(key))
        ReviewStore.record(waiting, waiting, EventKind.HINT_SHOWN)
        assertEquals(newer, localStorage.getItem(key))
        finish()
        ReviewStore.record(waiting, waiting, EventKind.HINT_SHOWN)
        assertNull(localStorage.getItem(key))
    }

    @Test fun aRecordingFromAnotherAttemptCannotBecomeThisSolvesReview() {
        start(givens = nearly)
        enter(0, 5)
        val key = ReviewStore.RUNNING_PREFIX + "easy_1#0"
        val text = assertNotNull(localStorage.getItem(key))
        localStorage.setItem(key, text.replace("easy_1#0", "easy_1#3"))
        finish()
        val replay = assertNotNull(ReviewStore.find("easy_1#0"))
        assertTrue(replay.timeline.partial)
        assertEquals(4, replay.steps.size)
    }

    @Test fun finishingDoesNotDeleteANewerFormatRecording() {
        start(givens = nearly)
        enter(0, 5)
        val key = ReviewStore.RUNNING_PREFIX + "easy_1#0"
        val newer = localStorage.getItem(key)!!.replace("\"version\":1", "\"version\":2")
        localStorage.setItem(key, newer)
        finish()
        assertEquals(newer, localStorage.getItem(key))
        assertTrue(reviews().isEmpty())
    }

    @Test fun aTabWithAnOlderBoardAddsNothing() {
        start(); enter(2, 4)
        val other = newApp()
        other.resumeGame(GameStateManager.loadGame("easy_1")!!)
        now += 10
        enter(3, 6)
        val recorded = localStorage.getItem(ReviewStore.RUNNING_PREFIX + "easy_1#0")
        other.selectedNumbers1.clear(); other.selectedCell = 5
        other.handleNumberClick(1, other.gameEngine.getCurrentGrid())
        assertEquals(recorded, localStorage.getItem(ReviewStore.RUNNING_PREFIX + "easy_1#0"))
        // It has caught up, and goes on
        other.selectedNumbers1.clear(); other.selectedCell = 5
        other.handleNumberClick(8, other.gameEngine.getCurrentGrid())
        app = other
        finish()
        assertEquals(51, ReviewStore.find("easy_1#0")!!.steps.size)
    }

    @Test fun aReviewDeletedInAnotherTabIsNotOpened() {
        solve("easy_1")
        app.showCompletionModal = false
        app.openScreen(AppScreen.PROGRESS)
        ReviewStore.deleteAll()
        press("review-easy_1#0")
        assertEquals(AppScreen.PROGRESS, app.currentScreen)
        assertEquals(0, document.querySelectorAll(".review-entry").length)
    }

    // ----- The screen -----

    @Test fun theWinDialogOffersAReviewAndTakesThePlayerBack() {
        solve("easy_1")
        val buttons = document.querySelectorAll(".completion-modal button").asList().map { (it as HTMLElement).className }
        assertEquals(1, buttons.count { it == "next-btn" })
        val before = snapshot()
        press("review-solve")
        assertEquals(AppScreen.REVIEW, app.currentScreen)
        assertNull(query(".completion-modal"))
        assertTrue("#1" in text(".review-puzzle") && localized("ui.replay.attempt", "number" to 1) in text(".review-puzzle"))
        press("review-leave")
        assertEquals(AppScreen.GAME, app.currentScreen)
        assertNotNull(query(".completion-modal"))
        assertEquals("review-solve", document.activeElement!!.getAttribute("data-key"))
        assertEquals(before, snapshot())
    }

    @Test fun lookingAtEverythingChangesNothingThatIsStored() {
        start("easy_2"); enter(2, 4)
        start("easy_1"); enter(2, 1); app.handleUndo(); app.saveCurrentState(newHint = true)
        finish()
        app.showCompletionModal = false
        app.openScreen(AppScreen.PROGRESS)
        app.showStreak = true
        val before = snapshot()
        repeat(2) {
            press("review-easy_1#0"); analyse()
            app.showMoment(0)
            for (i in app.review.moments!!.indices) {
                press("moment-$i")
                assertEquals(localized("ui.replay.question"), text("[data-key='review-text']"))
                repeat(4) { press("review-more") }
                assertEquals(ReviewStage.MOVE, app.review.stage)
                press("review-less"); press("review-hide")
                assertEquals(ReviewStage.QUESTION, app.review.stage)
            }
            press("review-first"); press("review-following"); press("review-last"); press("review-previous")
            for (key in listOf("5", "n", "h", "p", "m", "b", "Delete", "z", " ", "PageDown", "ArrowLeft"))
                KeyboardHandler.handleKeyPress(app, key, key == "z", false, false, false, app.gameEngine.getCurrentGrid(), null)
            assertEquals(AppScreen.REVIEW, app.currentScreen)
            KeyboardHandler.handleKeyPress(app, "Escape", false, false, false, false, app.gameEngine.getCurrentGrid(), null)
            assertEquals(AppScreen.PROGRESS, app.currentScreen)
            assertEquals("review-easy_1#0", document.activeElement!!.getAttribute("data-key"))
        }
        assertEquals(before, snapshot())
    }

    @Test fun analysisRespectsAPlayerWhoAlreadyReturnedToTheBeginning(): Promise<Unit> {
        solve("easy_1")
        app.openReview("easy_1#0")
        app.showPosition(1)
        app.showPosition(0)
        return Promise<Unit> { done, _ ->
            fun waitForAnalysis() {
                if (app.review.moments != null) done(Unit) else kotlinx.browser.window.setTimeout({ waitForAnalysis() }, 10)
            }
            waitForAnalysis()
        }.then {
            assertTrue(app.review.moments!!.isNotEmpty())
            assertNull(app.review.moment)
            assertEquals(0, app.review.position)
        }
    }

    @Test fun theBoardShowsThePositionBeforeTheMove() {
        start(); enter(2, 4); enter(3, 6); finish()
        review()
        app.showPosition(1)
        val cells = document.querySelectorAll(".learn-board .cell").asList().map { it as HTMLElement }
        assertEquals("4", cells[2].querySelector(".cell-value")?.textContent)
        assertNull(cells[3].querySelector(".cell-value"))
        assertTrue(cells[3].classList.contains("mark-next") && localized("ui.replay.cell.next") in cells[3].getAttribute("aria-label")!!)
        assertTrue("6" in text(".learn-panel .learn-text"))
        assertEquals("true", query(".learn-board .sudoku-grid")!!.getAttribute("aria-readonly"))
        // Keys act on the board only while it has focus
        cells[0].focus(); app.review.cursor = 0
        assertTrue(app.handleReviewKey("PageDown", false))
        assertEquals(2, app.review.position)
        query("[data-key='review-leave']")!!.focus()
        assertFalse(app.handleReviewKey("PageDown", false))
        assertFalse(app.handleReviewKey("5", false))
    }

    @Test fun theAnswerIsGivenAwayStepByStep() {
        start(); enter(2, 4); app.saveCurrentState(newHint = true); finish()
        review()
        app.showMoment(0)
        val moment = app.review.current!!
        assertEquals(MomentReason.HINT, moment.reason)
        val move = moveText(moment.pattern.placements, moment.pattern.eliminations)
        for (stage in listOf(ReviewStage.QUESTION, ReviewStage.AREA, ReviewStage.PATTERN)) {
            assertEquals(stage, app.review.stage)
            assertFalse(move in text("#app"), "$stage")
            assertEquals(0, document.querySelectorAll(".mark-place, .mark-next").length, "$stage")
            assertFalse(nextText(app.review.replay!!, moment.position) in text("#app"))
            press("review-more")
        }
        assertTrue(document.querySelectorAll(".mark-blocker").length > 0)
        press("review-more")
        assertTrue(move in text(".learn-text") && nextText(app.review.replay!!, moment.position) in text(".learn-text"))
        assertTrue(document.querySelectorAll(".mark-place").length > 0 && document.querySelectorAll(".mark-next").length > 0)
        assertEquals("true", query("[data-key='review-more']")!!.getAttribute("aria-disabled"))
        press("review-hide")
        assertEquals(moment.position, app.review.position)
        assertEquals(0, document.querySelectorAll(".mark-place, .mark-next, .mark-blocker").length)
    }

    @Test fun deletingTheReviewOnShowLeadsBackToTheList() {
        solve("easy_1")
        app.showCompletionModal = false
        app.openScreen(AppScreen.PROGRESS)
        press("review-easy_1#0"); press("review-delete"); click(".confirm-modal .next-btn")
        assertEquals(AppScreen.PROGRESS, app.currentScreen)
        assertEquals(emptyList(), reviews())
        assertEquals("reviews", document.activeElement!!.getAttribute("data-key"))
        assertEquals(1, PlayHistory.load().list.size)
    }

    // ----- Learn and practice -----

    private fun withLessons(test: () -> Unit): Promise<Unit> {
        LanguageConfig.setLanguage("en")
        return preloadLanguages(listOf("en")).then {
            Promise<Unit> { done, _ -> if (LearnLibrary.ready) done(Unit) else LearnLibrary.load { done(Unit) } }
        }.then { it }.then { test() }
    }
    private fun atReason(): Moment {
        start(); enter(2, 4); app.saveCurrentState(newHint = true); finish()
        review(); app.showMoment(0); app.showReviewStage(ReviewStage.WHY)
        return app.review.current!!
    }
    private fun assertBack(moment: Moment, focus: String) {
        assertEquals(AppScreen.REVIEW, app.currentScreen)
        assertEquals(moment.position to ReviewStage.WHY, app.review.position to app.review.stage)
        assertSame(moment, app.review.current)
        assertEquals(focus, document.activeElement!!.getAttribute("data-key"))
    }

    @Test fun aLessonLeadsBackToTheSameMoment() = withLessons {
        val moment = atReason()
        press("review-lesson")
        assertEquals(moment.technique, (app.learn.view as LearnView.Lesson).technique)
        assertEquals(localized("ui.replay.return"), text("[data-key='learn-return']"))
        press("learn-return")
        assertBack(moment, "review-lesson")
        press("review-lesson"); app.learnBack()
        assertBack(moment, "review-lesson")
    }

    @Test fun practiceIsASessionOfTheSameTechnique() = withLessons {
        val moment = atReason()
        assertNull(PracticeLog.session())
        press("review-practise")
        val round = PracticeLog.session()!!
        assertEquals(setOf(moment.technique), round.items.map { it.exercise.substringBefore('/') }.toSet())
        assertEquals(3, round.items.size)
        assertEquals(emptyList(), storedKeys(LearnProgress.PREFIX), "nothing counts before it is answered")
        press("session-exit")
        assertBack(moment, "review-practise")
        assertEquals(round.id, PracticeLog.session()!!.id)
        assertEquals(PracticePlan(), app.learn.plan)
    }

    @Test fun anUnfinishedSessionOfAnotherTabIsProtected() = withLessons {
        val moment = atReason()
        val round = PracticeRound("other-tab", LearnProgress.generation(), false, listOf(RoundItem("x-wing/1", Reason.NEW)))
        PracticeLog.save(round)
        press("review-practise")
        assertEquals("other-tab", PracticeLog.session()!!.id)
        assertEquals("session-resume", document.activeElement!!.getAttribute("data-key"))
        app.learnBack()
        assertBack(moment, "review-practise")
    }

    // ----- What leaves the browser -----

    @Test fun onlyTheRecoveryExportHoldsTimelines() {
        solve("easy_1")
        start("easy_2"); enter(2, 4)
        assertTrue(ReviewStore.PREFIX + "easy_1#0" in GameStateManager.recoveryData() && ReviewStore.RUNNING_PREFIX + "easy_2#0" in GameStateManager.recoveryData())
        assertFalse("events" in localStorage.getItem("nice_sudoku_saved_games")!!)
        app.openScreen(AppScreen.IMPORT_EXPORT)
        val events = json.decodeFromString<Timeline>(localStorage.getItem(ReviewStore.RUNNING_PREFIX + "easy_2#0")!!).events
        val shown = query("#app")!!.innerHTML + document.querySelectorAll("textarea, input").asList().joinToString { it.asDynamic().value as? String ?: "" }
        assertFalse(events in shown || "timeline" in shown)
    }
}
