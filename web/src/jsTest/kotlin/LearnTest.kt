import adapter.HintStatus
import domain.*
import domain.learn.*
import i18n.LanguageConfig
import i18n.preloadLanguages
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.get
import kotlin.js.Promise
import kotlin.test.*

private const val PUZZLE = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
private const val SOLVED = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
private val LANGUAGES = listOf("en", "es", "de", "zh", "hi", "fr", "ar", "bn", "ru", "pt", "ur")

/** Lessons, practice, learning records and step-by-step hints, in the real app and DOM. */
class LearnTest {
    private lateinit var app: SudokuApp
    private var now = 1_000_000L
    private var date = CivilDate(2026, 12, 24)
    private val realFetch: dynamic = window.asDynamic().fetch

    @BeforeTest fun setup() {
        localStorage.clear()
        document.body!!.innerHTML = "<div id='app'></div>"
        GameStateManager.storageWarning = null
        GameStateManager.loadAllGames()
        PuzzleLibrary.puzzleCache.clear()
        DifficultyCategory.entries.forEach { PuzzleLibrary.puzzleCache[it] = emptyList() }
        app = SudokuApp().also { it.clock = { now }; it.today = { date } }
    }

    @AfterTest fun restore() {
        window.asDynamic().fetch = realFetch
        LanguageConfig.setLanguage("en")
    }

    private fun wait(ms: Int): Promise<Unit> = Promise { done, _ -> window.setTimeout({ done(Unit) }, ms) }
    private fun query(selector: String) = document.querySelector(selector) as? HTMLElement
    private fun press(key: String) = assertNotNull(query("[data-key='$key']"), key).click()
    private fun key(key: String, ctrl: Boolean = false) = KeyboardHandler.handleKeyPress(app, key, ctrl, false, false, false, app.gameEngine.getCurrentGrid(), null)
    private fun text(selector: String = "#app") = query(selector)?.textContent.orEmpty()
    private fun start(id: String = "easy_1") =
        app.startNewGame(PuzzleDefinition(id = id, puzzleString = PUZZLE, difficulty = 12f, category = DifficultyCategory.EASY, solution = SOLVED))
    private fun value(cell: Int) = app.gameEngine.getCurrentGrid().getCell(cell).value
    private fun marks(cell: Int) = app.gameEngine.getCurrentGrid().getCell(cell).displayCandidates.toSet()

    /** The lessons as they are shipped, in [languages]. */
    private fun lessons(languages: List<String> = listOf("en")): Promise<Unit> = preloadLanguages(languages).then {
        languages.fold(Promise.resolve(Unit)) { before, language ->
            before.then { LanguageConfig.setLanguage(language); Promise<Unit> { done, _ -> if (LearnLibrary.ready) done(Unit) else LearnLibrary.load { done(Unit) } } }.then { it }
        }
    }.then { it }.then { LanguageConfig.setLanguage(languages.first()); assertTrue(LearnLibrary.ready) }

    private fun session() = (app.learn.view as LearnView.Practice).session
    private fun choose(marks: Collection<Mark>) = marks.forEach { app.learn.cursor = it.cell; app.chooseDigit(it.digit) }

    // ----- Texts -----

    @Test fun everyExerciseAndHintStepIsCompleteInEveryLanguage() = lessons(LANGUAGES).then {
        val gap = Regex("""\{\{|\}\}|\bnull\b|\bundefined\b|\[(ui|lessons|basics|compare\w*)[.\]]""")
        var checked = 0
        for (language in LANGUAGES) {
            LanguageConfig.setLanguage(language)
            for (exercise in LearnLibrary.exercises) {
                val texts = buildList {
                    add(askText(exercise)); add(explanationText(exercise)); add(recogniseText(exercise)); add(identifiedText(PracticeSession(exercise, true)))
                    if (exercise.isExample) for (step in LessonStep.entries) { add(lessonStepText(exercise, step)); addAll(lessonMarks(exercise, step).legend) }
                    addAll(patternMarks(exercise.pattern(), exercise.position(), cover = true, effects = true).legend)
                    add(patternText(exercise.pattern(), exercise.position(), guarded = true))
                    val session = PracticeSession(exercise, true)
                    for (verdict in listOf(Verdict.Empty, Verdict.Partial(1, 2), Verdict.OtherMove(Mark(0, 1), "x-wing"), Verdict.PatternCell(Mark(0, 1)), Verdict.NotSeen(Mark(0, 1)), Verdict.Unproven(Mark(0, 1))))
                        add(verdictText(verdict, session))
                    exercise.answers.first().forEach { session.toggle(it) }
                    add(verdictText(session.submit(), session))
                }
                for (text in texts) { assertTrue(text.isNotBlank() && !gap.containsMatchIn(text), "$language ${exercise.id}: $text"); checked++ }
            }
            for (entry in TechniqueCatalog.entries) assertFalse(gap.containsMatchIn(techniqueName(entry.id) + techniqueSummary(entry.id)), "$language ${entry.id}")
        }
        assertTrue(checked > 5000)
    }

    @Test fun theBoardMarksWhatTheTextSays() = lessons().then {
        for (exercise in LearnLibrary.exercises.filter { it.isExample }) {
            val pattern = exercise.pattern()
            for (step in listOf(LessonStep.LOOK, LessonStep.PATTERN, LessonStep.WHY, LessonStep.TRAP)) {
                val marks = lessonMarks(exercise, step)
                assertTrue(marks.digits.values.none { it == Role.PLACE || it == Role.REMOVE }, "${exercise.id} $step shows the move too early")
            }
            val move = lessonMarks(exercise, LessonStep.MOVE)
            assertEquals(pattern.effects, move.digits.filterValues { it == Role.PLACE || it == Role.REMOVE }.keys)
            for (mark in pattern.effects) assertContains(lessonStepText(exercise, LessonStep.MOVE), "R${mark.cell / 9 + 1}C${mark.cell % 9 + 1}")
            // A cell that only loses a candidate is never shown as part of the pattern
            if (pattern.placements.isEmpty()) for (mark in pattern.eliminations) if (mark.cell !in pattern.cells) assertNull(move.cells[mark.cell], exercise.id)
            val miss = exercise.nearMiss!!
            assertTrue(miss.cells.all { lessonMarks(exercise, LessonStep.TRAP).cells[it] == Role.LOOKALIKE })
        }
    }

    // ----- Practice -----

    @Test fun solveFirstHalfOnScreen() = solveOnScreen(0)
    @Test fun solveSecondHalfOnScreen() = solveOnScreen(48)

    private fun solveOnScreen(offset: Int) = lessons().then {
        app.openLearn()
        val exercises = LearnLibrary.exercises.filter { !it.isExample }
        assertEquals(96, exercises.size)
        for (exercise in exercises.subList(offset, offset + 48)) {
            app.startExercise(exercise, mixed = false)
            assertNull(query(".learn-board .mark-pattern, .learn-board .mark-place, .learn-board .mark-remove"), "${exercise.id} starts without help")
            choose(exercise.answers.first().shuffled())
            press("learn-submit")
            assertTrue(session().solved && session().alone, exercise.id)
            assertNotNull(query(".learn-feedback.right"), exercise.id)
            assertTrue(LearnProgress.load().of(exercise).alone)
        }
        assertEquals(48, LearnProgress.load().byId.size)
        assertTrue(PlayHistory.load().list.isEmpty())
    }

    @Test fun helpAndSecondTriesAreNotCountedAsAlone() = lessons().then {
        val exercise = LearnLibrary.practice("claiming").first()
        val answer = exercise.answers.first()
        app.openLearn()
        app.startExercise(exercise, false)
        press("learn-reveal"); choose(answer); press("learn-submit")
        assertFalse(session().alone)
        press("learn-again"); choose(answer); press("learn-submit")
        assertFalse(session().alone, "not right after the answer was shown")
        assertEquals(false to true, LearnProgress.load().of(exercise).let { it.alone to it.helped })
        date = date.plusDays(1)
        app.startExercise(exercise, false)
        choose(answer); press("learn-submit")
        assertTrue(session().alone, "another day is a fresh start")
        // A wrong first answer is not alone either
        val other = LearnLibrary.practice("claiming")[1]
        app.startExercise(other, false)
        val wrong = (0..80).firstNotNullOf { cell -> Exercise.digitsOf(other.candidates[cell]).map { Mark(cell, it) }.firstOrNull { it !in other.answers.flatten() } }
        choose(listOf(wrong)); press("learn-submit"); assertFalse(session().solved)
        press("learn-clear"); choose(other.answers.first()); press("learn-submit")
        assertTrue(session().solved); assertFalse(session().alone)
    }

    @Test fun anotherTabsRevealPreventsIndependentCreditOnAnAlreadyOpenExercise() = lessons().then {
        val exercise = LearnLibrary.practice("claiming").first()
        app.openLearn()
        app.startExercise(exercise, false)
        LearnProgress.update(exercise.id) { it.copy(triedOn = date.epochDay) }
        choose(exercise.answers.first())
        press("learn-submit")
        assertTrue(session().solved)
        assertFalse(session().alone)
        assertFalse(LearnProgress.load().of(exercise).alone)
    }

    @Test fun escapeInALessonPreservesTheUnderlyingHintExplanation() = lessons().then {
        start()
        app.showHints = true
        app.showExplanation = true
        app.explanationStepIndex = 2
        app.openLearn("claiming", fromHint = true)
        key("Escape")
        assertEquals(LearnView.Guide, app.learn.view)
        key("Escape")
        assertEquals(AppScreen.GAME, app.currentScreen)
        assertTrue(app.showExplanation)
        assertEquals(2, app.explanationStepIndex)
    }

    @Test fun directGridFocusDeterminesWhereThePracticeDigitGoes() = lessons().then {
        val exercise = LearnLibrary.practice("naked-single").first()
        app.openLearn()
        app.startExercise(exercise, false)
        val mark = exercise.answers.first().first()
        app.learn.cursor = (mark.cell + 1) % 81
        (document.querySelectorAll(".learn-board .cell").item(mark.cell) as HTMLElement).focus()
        key(mark.digit.toString())
        assertEquals(setOf(mark), session().answer)
    }

    @Test fun keysPlayOnThePracticeBoardOnly() = lessons().then {
        start()
        app.selectedCell = 2
        val state = app.currentGame!!.currentState
        app.openLearn()
        val exercise = LearnLibrary.practice("naked-single").first()
        app.startExercise(exercise, false)
        val mark = exercise.answers.first().first()
        query(".learn-board .cell[tabindex='0']")!!.focus()
        app.learn.cursor = mark.cell; app.render()
        key("${mark.digit}"); assertEquals(setOf(mark), session().answer)
        key("z", ctrl = true); assertTrue(session().answer.isEmpty())
        key("${mark.digit}"); key("Delete"); assertTrue(session().answer.isEmpty())
        assertFalse(key("h")); assertFalse(app.showHints, "game shortcuts are off")
        key("${mark.digit}"); key("Enter"); assertTrue(session().solved)
        key("Escape"); assertEquals(LearnView.Guide, app.learn.view)
        key("Escape"); assertEquals(AppScreen.GAME, app.currentScreen)
        assertEquals(state, app.currentGame!!.currentState)
        assertEquals(2, app.selectedCell)
        assertFalse(app.isPaused)
    }

    @Test fun lessonsTakeNoPlayTimeAndAPausedGameStaysPaused() = lessons().then {
        start()
        now += 5_000; app.openLearn(); now += 600_000; app.leaveLearn()
        assertFalse(app.isPaused); assertEquals(5_000L, app.elapsedPlayTime())
        now += 1_000; app.pauseGame(); now += 9_000; app.openScreen(AppScreen.SETTINGS); app.openLearn("xyz-wing"); app.leaveLearn()
        assertTrue(app.isPaused); assertEquals(6_000L, app.elapsedPlayTime())
        // Another puzzle is not started by a return that was meant for the first
        app.resumeGame(); app.openLearn(); start("easy_2"); app.pauseGame(); app.openScreen(AppScreen.LEARN); app.leaveLearn()
        assertTrue(app.isPaused)
    }

    // ----- Records -----

    @Test fun recordsOfTwoTabsAddUpAndAResetWinsOverOldOnes() {
        LearnProgress.update("pointing/1") { it.copy(helped = true) }
        LearnProgress.update("pointing/1") { it.copy(alone = true) }
        assertEquals(true to true, LearnProgress.load().byId.getValue("pointing/1").let { it.alone to it.helped })
        val old = localStorage.getItem("nice_sudoku_learn_pointing/1")!!
        assertTrue(LearnProgress.reset())
        assertTrue(LearnProgress.load().byId.isEmpty())
        localStorage.setItem("nice_sudoku_learn_pointing/1", old)  // Written late by another tab
        assertTrue(LearnProgress.load().byId.isEmpty(), "a record from before the reset does not come back")
        LearnProgress.update("pointing/1") { it.copy(helped = true) }
        assertEquals(false to true, LearnProgress.load().byId.getValue("pointing/1").let { it.alone to it.helped })
    }

    @Test fun unreadableRecordsAreKeptAndReported() {
        localStorage.setItem("nice_sudoku_learn_x-wing/1", "{broken")
        LearnProgress.update("x-wing/1") { it.copy(alone = true) }
        assertEquals("{broken", localStorage.getItem("nice_sudoku_learn_x-wing/1"))
        assertFalse(LearnProgress.load().complete)
        assertTrue(LearnProgress.reset())
        assertEquals("{broken", localStorage.getItem("nice_sudoku_learn_x-wing/1"))
        assertContains(GameStateManager.recoveryData(), "nice_sudoku_learn_x-wing/1")
        localStorage.setItem(LearnProgress.STATE_KEY, "?")
        assertTrue(LearnProgress.reset()); assertContains(GameStateManager.recoveryData(), "nice_sudoku_unreadable_learn_state")
    }

    @Test fun clearingStatisticsAndLearningAreSeparate() {
        LearnProgress.update("pointing/1") { it.copy(alone = true) }
        PlayHistory.clear()
        assertTrue(LearnProgress.load().byId.getValue("pointing/1").alone)
        val before = localStorage.getItem("nice_sudoku_history_state")
        LearnProgress.reset()
        assertEquals(before, localStorage.getItem("nice_sudoku_history_state"))
    }

    // ----- Hints -----

    private fun answer(body: String, status: Int = 200): dynamic {
        val response = js("({})"); response.ok = status == 200; response.status = status; response.text = { Promise.resolve(body) }
        return response
    }
    /** Open the hints with [found] as the solver's answer, in the form of TechniqueMatchDto. */
    private fun hints(found: String): Promise<Unit> {
        window.asDynamic().fetch = { _: dynamic, _: dynamic -> Promise.resolve<dynamic>(answer("""{"success":true,"techniques":{"t":[$found]}}""")) }
        app.gameEngine.onLoadingStateChanged = { app.isLoadingHints = it; app.render() }
        app.gameEngine.onHintsReady = { app.hintsReady() }
        app.toggleHints()
        return wait(30)
    }
    @Test fun releaseNotesDoNotReplaceTheFirstRunButtons() = preloadLanguages(listOf("en")).then {
        app.firstRun = true
        app.offerPresets()
        val button = assertNotNull(query(".preset-btn"))
        window.asDynamic().fetch = { _: dynamic -> Promise.resolve<dynamic>(answer("# $APP_VERSION - 2026-12-25")) }
        app.loadChangelog()
        wait(30).then {
            assertFalse(app.changelogLoading)
            assertEquals(APP_VERSION, GameStateManager.getLastSeenVersion())
            assertSame(button, query(".preset-btn"))
        }
    }.then { it }

    private val hidden = """{"id":"a","techniqueName":"Hidden Single","description":"","highlightCells":[24],"solvedCells":[{"cell":24,"digit":5}],"eliminations":[]}"""

    @Test fun aHintIsRevealedInStepsAndAppliedOnceOnRequest() = preloadLanguages(listOf("en")).then {
        app.progressiveHints = true
        start()
        app.gameEngine.toggleCandidate(2, 1); app.saveCurrentState()
        hints(hidden)
    }.then { it }.then {
        val stepped = app.steppedHint()!!
        assertEquals(HintStage.entries, stepped.stages)
        assertFalse("Hidden Single" in text() || "R3C7" in text(".stepped"))
        assertNull(query("[data-key='hint-apply']"))
        app.applyHint(stepped); assertNull(value(24), "nothing is applied before the move is shown")
        press("hint-more"); assertContains(text(".stepped"), "Hidden Single"); assertFalse("R3C7" in text(".stepped"))
        press("hint-more"); assertFalse("R3C7" in text(".stepped") || "Place" in text(".stepped")); assertNull(query(".hint-step-highlight, .candidate[class*='hint-']"))
        press("hint-more"); assertContains(text(".stepped"), "Place 5 in"); assertNotNull(query(".hint-candidate-target"))
        val state = app.currentGame!!.currentState
        val marks = (0..80).map(::marks); val undo = app.gameEngine.getActionStack().size
        press("hint-apply")
        assertEquals(5, value(24)); assertEquals(undo + 1, app.gameEngine.getActionStack().size)
        assertEquals(1, app.currentGame!!.hintCount); assertEquals(0, app.currentGame!!.mistakeCount)
        app.applyHint(stepped)
        assertEquals(undo + 1, app.gameEngine.getActionStack().size, "a hint is applied once")
        app.handleUndo()
        assertEquals(state, app.currentGame!!.currentState); assertEquals(marks, (0..80).map(::marks))
    }

    @Test fun onlyTheSelectedHintCanBeApplied() = preloadLanguages(listOf("en")).then {
        app.progressiveHints = true
        start()
        hints(hidden + "," + hidden.replace("\"a\"", "\"b\"").replace("24", "40"))
    }.then { it }.then {
        val first = app.steppedHint()!!
        app.showHint(1)
        app.showHintStage(HintStage.MOVE)
        assertNotNull(app.steppedHint())
        app.applyHint(first)
        assertNull(value(24))
        assertNull(value(40))
        assertFalse(app.gameEngine.canUndo())
    }

    @Test fun anOutdatedOrPausedHintIsNeverApplied() = preloadLanguages(listOf("en")).then {
        app.progressiveHints = true
        start(); hints(hidden)
    }.then { it }.then {
        val stepped = app.steppedHint()!!
        app.showHintStage(HintStage.MOVE)
        app.pauseGame(); app.applyHint(stepped); assertNull(value(24)); app.resumeGame()
        app.gameEngine.setCellValue(2, 4); app.saveCurrentState(); app.hintStage = HintStage.MOVE
        app.applyHint(stepped)
        assertNull(value(24)); assertEquals(HintStatus.STALE, app.gameEngine.hintStatus)
        assertContains(text("#toast, .toast"), "has changed")
    }

    @Test fun aPatternThatCannotBeConfirmedIsNotExplained() = preloadLanguages(listOf("en")).then {
        app.progressiveHints = true
        start()
        // The solver names an XY-Wing without saying which cell is the hinge, and there is none on this board
        hints("""{"id":"b","techniqueName":"XY-Wing","description":"","highlightCells":[2,3,5],"eliminations":[{"digit":${marks(3).last()},"cells":[3]}]}""")
    }.then { it }.then {
        val stepped = app.steppedHint()!!
        assertNull(stepped.pattern); assertFalse(HintStage.PATTERN in stepped.stages)
        app.showHintStage(HintStage.TECHNIQUE); assertFalse("inge" in text(".stepped").substringAfter("cannot be explained"))
        app.showHintStage(HintStage.PATTERN); assertEquals(HintStage.TECHNIQUE, app.hintStage)
        assertFalse(3 in stepped.boardHint(HintStage.MOVE)!!.highlightCells, "a cell that loses a candidate is not marked as part of the pattern")
    }

    @Test fun afterAnAppliedHintNotesCanBeResetAndUndoStillWorks() = preloadLanguages(listOf("en")).then {
        app.progressiveHints = true
        start(); hints(hidden)
    }.then { it }.then {
        app.showHintStage(HintStage.MOVE); press("hint-apply")
        app.applyCandidateMode(CandidateMode.MANUAL)
        assertEquals(5, value(24)); assertTrue((0..80).all { marks(it).isEmpty() })
        app.handleUndo(); assertNull(value(24)); assertTrue(marks(24).isEmpty())
    }

    @Test fun aFailedSearchSaysWhyAndAnotherTryIsFree(): Promise<Unit> {
        var asked = 0
        return preloadLanguages(listOf("en")).then {
            start()
            app.gameEngine.onLoadingStateChanged = { app.isLoadingHints = it; app.render() }
            app.gameEngine.onHintsReady = { app.hintsReady() }
            window.asDynamic().fetch = { _: dynamic, _: dynamic -> asked++; Promise.resolve<dynamic>(answer("", 429)) }
            app.toggleHints(); wait(30)
        }.then { it }.then {
            assertContains(text(), "Too many hint requests"); assertEquals(1, asked); assertEquals(1, app.currentGame!!.hintCount)
            window.asDynamic().fetch = { _: dynamic, _: dynamic -> asked++; Promise.resolve<dynamic>(answer("""{"success":true,"techniques":{"t":[$hidden]}}""")) }
            press("hint-retry"); wait(30)
        }.then { it }.then {
            assertEquals(2, asked); assertEquals(1, app.currentGame!!.hintCount); assertContains(text(), "Hidden Single")
            app.gameEngine.setCellValue(2, 4); app.saveCurrentState(); app.render()
            assertContains(text(), "has changed"); press("hint-retry"); wait(30)
        }.then { it }.then { assertEquals(2, app.currentGame!!.hintCount, "a new answer counts") }
    }

    @Test fun leavingForALessonStopsASearchButKeepsHintsThatArrived() = lessons().then {
        start(); hints(hidden)
    }.then { it }.then {
        app.openLearn("hidden-single", fromHint = true)
        assertEquals(LearnView.Lesson("hidden-single"), app.learn.view)
        app.leaveLearn()
        assertTrue(app.showHints); assertEquals(1, app.gameEngine.getHints().size); assertEquals(1, app.currentGame!!.hintCount)
        app.dismissHints()
        window.asDynamic().fetch = { _: dynamic, _: dynamic -> Promise<dynamic> { _, _ -> } }
        app.toggleHints(); wait(10)
    }.then { it }.then {
        app.openLearn(); assertEquals(HintStatus.INTERRUPTED, app.gameEngine.hintStatus); assertFalse(app.isLoadingHints)
    }
}
