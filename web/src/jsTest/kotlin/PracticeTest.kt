import domain.*
import domain.learn.*
import i18n.LanguageConfig
import i18n.preloadLanguages
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.asList
import org.w3c.dom.get
import kotlin.js.Promise
import kotlin.test.*

private const val PUZZLE = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
private const val SESSION_KEY = "nice_sudoku_practice_session"

/** Practice sessions, recognising techniques, and My practice, in the real app and DOM. */
class PracticeTest {
    private lateinit var app: SudokuApp
    private var now = 1_000_000L
    private var date = CivilDate(2026, 12, 24)
    private val realSet: dynamic = js("Storage.prototype.setItem")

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
        val set = realSet
        js("Storage.prototype.setItem = set")
        LanguageConfig.setLanguage("en")
    }

    private fun lessons(test: () -> Unit): Promise<Unit> = preloadLanguages(listOf("en")).then {
        LanguageConfig.setLanguage("en")
        Promise<Unit> { done, _ -> if (LearnLibrary.ready) done(Unit) else LearnLibrary.load { done(Unit) } }
    }.then { it }.then { app.openLearn(); test() }

    private fun query(selector: String) = document.querySelector(selector) as? HTMLElement
    private fun shown(key: String) = query("[data-key='$key']")
    private fun press(key: String) = assertNotNull(shown(key), key).click()
    private fun key(key: String) = KeyboardHandler.handleKeyPress(app, key, false, false, false, false, app.gameEngine.getCurrentGrid(), null)
    private fun text(selector: String = "#app") = query(selector)?.textContent.orEmpty()
    private fun practice() = app.learn.view as LearnView.Practice
    private fun session() = practice().session
    private fun choose(marks: Collection<Mark>) = marks.forEach { app.learn.cursor = it.cell; app.chooseDigit(it.digit) }
    private fun solve() { choose(session().exercise.answers.first()); press("learn-submit"); assertTrue(session().solved, session().exercise.id) }
    private fun wrong(exercise: Exercise) = (0..80).firstNotNullOf { cell -> Exercise.digitsOf(exercise.candidates[cell]).map { Mark(cell, it) }.firstOrNull { it !in exercise.answers.flatten() } }
    private fun answerWrongly() { choose(listOf(wrong(session().exercise))); press("learn-submit"); assertFalse(session().solved); press("learn-clear") }
    private fun review(id: String) = PracticeLog.load().of(id)
    private fun learnt(id: String) = LearnProgress.load().byId[id]
    private fun recognise() { app.learn.plan = PracticePlan(recognition = true); app.startSession() }
    private fun rightChoice() = "choice-${session().choices.indexOf(session().exercise.technique)}"
    private fun wrongChoice() = "choice-${session().choices.indexOfFirst { it != session().exercise.technique }}"
    private fun everything() = (0 until localStorage.length).map { localStorage.key(it)!! }.sorted().associateWith { localStorage.getItem(it) }

    // ----- A session from beginning to end -----

    @Test fun aBeginnerGetsFiveQuestionsAndASummary() = lessons {
        assertContains(text(".learn-session"), "New here?")
        press("session-start")
        val asked = mutableListOf<String>()
        for (number in 1..5) {
            assertContains(text(".learn-count"), "Question $number of 5")
            assertContains(text(".learn-count"), "A good place to begin")
            assertTrue(session().exercise.technique in FIRST_TECHNIQUES)
            asked += session().exercise.givens
            when (number) {
                2 -> { press("learn-reveal"); press("session-skip") }
                3 -> press("session-skip")
                4 -> { answerWrongly(); solve(); press("session-next") }
                else -> { solve(); press("session-next") }
            }
        }
        assertEquals(5, asked.toSet().size, "no board twice")
        val round = (app.learn.view as LearnView.Summary).round
        assertEquals(listOf(2, 2, 1), QuestionOutcome.entries.map(round::count))
        assertEquals("learn-summary", query("[data-screen]")!!.getAttribute("data-screen"))
        assertContains(text(".learn-totals"), "On your own: 2")
        assertContains(text(".learn-totals"), "Skipped: 1")
        assertContains(text(), "Suggested next lesson")
        assertNull(localStorage.getItem(SESSION_KEY), "a finished session is not offered again")
        // Skipping is not an attempt
        assertEquals(4, LearnProgress.load().byId.values.count { it.triedOn != null })
        assertTrue(PlayHistory.load().list.isEmpty())
        press("session-lesson"); assertTrue(app.learn.view is LearnView.Lesson)
    }

    @Test fun sizeSourceAndTechniquesDecideWhatIsAsked() = lessons {
        press("session-options")
        assertEquals("true", shown("size-5")!!.getAttribute("aria-pressed"))
        press("size-3"); assertContains(text(".learn-plan"), "This session has 3 questions")
        press("source-techniques"); assertContains(text(".learn-plan"), "Choose a technique first"); assertNull(shown("session-start"))
        press("pick-skyscraper"); press("pick-swordfish"); press("size-10")
        assertContains(text(".learn-plan"), "This session has 10 questions")
        press("pick-swordfish")
        assertContains(text(".learn-plan"), "This session has 6 questions"); assertContains(text(".learn-plan"), "Fewer positions")
        press("session-start")
        assertEquals(6, practice().question!!.round.items.size)
        assertEquals("skyscraper", session().exercise.technique)
        key("Escape"); assertEquals(LearnView.Guide, app.learn.view); press("session-discard")
        press("session-options"); press("source-family"); press("family-fish"); press("session-start")
        assertTrue(practice().question!!.round.items.all { it.exercise.substringBefore('/') in setOf("x-wing", "swordfish") })
    }

    @Test fun whatNeededHelpComesBackTheNextDayWithItsReason() = lessons {
        press("session-start"); val id = session().exercise.id
        press("learn-why"); solve(); press("session-exit"); press("session-discard")
        assertTrue(app.plannedQuestions(PracticePlan()).none { it.exercise.id == id }, "not again on the same day")
        date = date.plusDays(1)
        val first = app.plannedQuestions(PracticePlan()).first()
        assertEquals(id to Reason.HELPED, first.exercise.id to first.reason)
        app.render(); press("session-start")
        assertContains(text(".learn-count"), "You needed help with it last time")
        solve()
        assertTrue(session().alone)
        assertEquals(1, review(id)!!.stage)
        assertEquals(true to true, learnt(id)!!.let { it.alone to it.helped }, "both have happened")
    }

    // ----- Each outcome once -----

    @Test fun anAttemptIsRecordedOnceWhateverFollows() = lessons {
        press("session-start"); solve()
        val id = session().exercise.id
        val stored = everything()
        assertEquals(1, review(id)!!.stage)
        app.submitAnswer(); app.submitAnswer(); app.undoAnswer(); app.clearAnswer(); app.render()
        assertTrue(session().solved)
        assertEquals(stored, everything())
        press("learn-why")
        assertTrue(session().alone, "looking at the reason afterwards changes nothing"); assertEquals(stored, everything())
        app.revealAnswer(); assertEquals(stored, everything())
        // A second tab that shows the same question, and a page that is loaded again
        val other = SudokuApp().also { it.clock = { now }; it.today = { date } }
        other.openLearn(); other.resumeSession()
        assertNotEquals(id, (other.learn.view as LearnView.Practice).session.exercise.id, "the answered question is not asked again")
        assertEquals(stored, everything())
    }

    @Test fun twoTabsWithTheSameQuestionCountItOnce() = lessons {
        press("session-start")
        val id = session().exercise.id
        val other = SudokuApp().also { it.clock = { now }; it.today = { date } }
        other.openLearn(); other.resumeSession()
        solve()
        val stored = everything()
        val view = other.learn.view as LearnView.Practice
        assertEquals(id, view.session.exercise.id)
        view.session.exercise.answers.first().forEach { view.session.toggle(it) }
        other.submitAnswer()
        assertEquals(stored, everything(), "neither the attempt nor the session changes")
        assertNotEquals(id, (other.learn.view as LearnView.Practice).session.exercise.id, "it goes on with the open question")
        assertEquals(QuestionOutcome.ALONE, PracticeLog.session()!!.items.first { it.exercise == id }.outcome)
    }

    @Test fun aRevealInAnotherTabLeavesNoIndependentCredit() = lessons {
        press("session-start")
        val exercise = session().exercise
        val other = SudokuApp().also { it.clock = { now }; it.today = { date } }
        other.openLearn(); other.startExercise(exercise, mixed = false); other.revealAnswer()
        app.render(); solve()
        assertFalse(session().alone)
        assertFalse(learnt(exercise.id)!!.alone)
        assertTrue(review(exercise.id)!!.needsHelp); assertEquals(0, review(exercise.id)!!.stage)
        assertEquals(1, PracticeLog.session()!!.count(QuestionOutcome.HELPED))
    }

    // ----- Interrupted, discarded, reset -----

    @Test fun anOldStartButtonCannotReplaceAnExistingSession() = lessons {
        val start = assertNotNull(shown("session-start"))
        app.startSession()
        solve()
        val saved = assertNotNull(PracticeLog.session())
        start.click()
        assertEquals(saved, PracticeLog.session())
    }

    @Test fun anOldDiscardButtonCannotRemoveANewerSession() = lessons {
        press("session-start")
        press("session-exit")
        val replacement = PracticeLog.session()!!.copy(id = "another-tab")
        PracticeLog.save(replacement)
        press("session-discard")
        assertEquals(replacement, PracticeLog.session())
        assertNotNull(shown("session-resume"))
    }

    @Test fun anInterruptedSessionIsResumedWhereItWasLeft() = lessons {
        press("session-start"); solve(); press("session-next")
        val second = session().exercise.id
        app.leaveLearn()
        setupAgain()
        assertContains(text(".learn-session"), "question 2 of 5")
        press("session-resume")
        assertEquals(second, session().exercise.id)
        // Help before leaving is remembered, although the question stays open
        press("learn-why"); press("session-exit"); press("session-resume"); solve()
        assertFalse(session().alone)
        press("session-exit"); press("session-discard")
        assertNull(localStorage.getItem(SESSION_KEY)); assertNotNull(shown("session-start"))
        assertEquals(2, LearnProgress.load().byId.size, "answers stay when a session is discarded")
    }

    private fun setupAgain() {
        app = SudokuApp().also { it.clock = { now }; it.today = { date } }
        app.openLearn()
    }

    @Test fun aResetEndsTheSessionAndNothingComesBack() = lessons {
        press("session-start"); solve(); press("session-next")
        val old = localStorage.getItem(SESSION_KEY)!!
        assertTrue(LearnProgress.reset())
        assertTrue(everything().keys.none { it.startsWith("nice_sudoku_practice_") })
        choose(session().exercise.answers.first()); press("learn-submit")
        assertEquals(LearnView.Guide, app.learn.view)
        assertTrue(LearnProgress.load().byId.isEmpty()); assertTrue(everything().keys.none { it.startsWith("nice_sudoku_practice_") })
        // Written late by a tab that did not know
        localStorage.setItem(SESSION_KEY, old)
        assertNull(PracticeLog.session()); app.render(); assertNull(shown("session-resume"))
        // An exercise outside a session that was opened before the reset
        app.startExercise(LearnLibrary.practice("pointing").first(), mixed = false)
        assertTrue(LearnProgress.reset())
        solve(); assertTrue(LearnProgress.load().byId.isEmpty())
        // The next one counts again
        app.startExercise(LearnLibrary.practice("pointing").first(), mixed = false); solve()
        assertEquals(1, LearnProgress.load().byId.size)
    }

    @Test fun theResetIsAskedForAndNamesTheSession() = lessons {
        press("session-start"); solve(); press("session-exit")
        press("practice-details"); press("learn-reset")
        assertContains(text(), "An unfinished practice session ends too")
        assertEquals(1, LearnProgress.load().byId.size, "nothing is forgotten before the answer")
        app.confirmRequest!!.onConfirm()
        assertTrue(LearnProgress.load().byId.isEmpty()); assertNull(PracticeLog.session())
    }

    // ----- Storage -----

    @Test fun unreadableRecordsAreKeptAndNeverOverwritten() = lessons {
        val exercise = LearnLibrary.practice("hidden-single").first()
        localStorage.setItem("nice_sudoku_practice_${exercise.id}", "{broken")
        localStorage.setItem(SESSION_KEY, "{also broken")
        app.render()
        assertContains(text(".learn-session"), "could not be read")
        assertNotNull(query(".learn-progress [role='alert']"))
        app.startExercise(exercise, false); solve()
        assertEquals("{broken", localStorage.getItem("nice_sudoku_practice_${exercise.id}"))
        app.showLearn(LearnView.Guide); press("session-start"); solve()
        assertNotNull(PracticeLog.session(), "a new session is possible")
        val export = GameStateManager.recoveryData()
        assertContains(export, "{broken"); assertContains(export, "also broken"); assertContains(export, SESSION_KEY)
        assertTrue(LearnProgress.reset()); assertContains(GameStateManager.recoveryData(), "{broken")
    }

    @Test fun aSessionGoesOnWhenNothingCanBeStored() = lessons {
        val refuse = js("(function() { throw new Error('full'); })")
        js("Storage.prototype.setItem = refuse")
        press("session-start"); solve(); press("session-next")
        assertContains(text(".learn-count"), "Question 2 of 5")
        solve(); press("session-next")
        assertContains(text(".learn-count"), "Question 3 of 5")
        assertNotNull(GameStateManager.storageWarning)
        assertTrue(everything().keys.none { it.startsWith("nice_sudoku_practice_") || it.startsWith("nice_sudoku_learn_") })
    }

    @Test fun recordsOf17AreUsedAndLeftReadableFor17() = lessons {
        val old = """{"id":"pointing/2","generation":0,"viewed":false,"alone":true,"helped":true,"triedOn":${date.plusDays(-5).epochDay}}"""
        localStorage.setItem("nice_sudoku_learn_pointing/2", old)
        val first = app.plannedQuestions(PracticePlan()).first()
        assertEquals("pointing/2" to Reason.DUE, first.exercise.id to first.reason)
        app.startSession(); assertEquals("pointing/2", session().exercise.id); solve()
        val now = localStorage.getItem("nice_sudoku_learn_pointing/2")!!
        assertEquals(old.replace("${date.plusDays(-5).epochDay}", "${date.epochDay}"), now, "only the date moves on, and no field is added")
        assertNotNull(localStorage.getItem("nice_sudoku_practice_pointing/2"))
    }

    // ----- Recognition -----

    @Test fun nothingOnThePageNamesTheTechniqueBeforeItIsRecognised() = lessons {
        LearnProgress.update("skyscraper/example") { it.copy(viewed = true) }
        app.learn.plan = PracticePlan(size = 10, source = PracticeSource.TECHNIQUES, techniques = TechniqueCatalog.courses.map { it.id }.toSet(), recognition = true)
        app.startSession()
        repeat(10) {
            val exercise = session().exercise
            val name = techniqueName(exercise.technique)
            val html = query("#app")!!.cloneNode(true) as HTMLElement
            assertEquals(session().choices.size, html.querySelectorAll(".learn-option").length)
            html.querySelector(".learn-choices")!!.remove()
            for (word in listOf(name, exercise.technique, exercise.id, reasonText(practice().question!!.item.reason)))
                assertFalse(html.innerHTML.contains(word, ignoreCase = true), "$word is given away in ${exercise.id}")
            assertFalse(exercise.technique in window.location.href || name in document.title)
            assertNull(query(".learn-board [class*='mark-pattern'], .learn-board [class*='mark-end'], .learn-links, .number-pad, [data-key='learn-why'], [data-key='learn-reveal']"))
            // Choosing alone says nothing either
            press(wrongChoice()); val label = query(".learn-option.on")!!.className; press(rightChoice()); assertEquals(label, query(".learn-option.on")!!.className)
            press("session-skip")
        }
    }

    @Test fun recognisingAndThenSolvingIsIndependent() = lessons {
        recognise()
        press("learn-submit"); assertContains(text("[data-key='learn-notice']"), "Choose a technique first"); assertNull(learnt(session().exercise.id))
        press(rightChoice()); press("learn-submit")
        assertContains(text("[data-key='learn-notice']"), "Yes: ")
        assertEquals("learn-question", (document.activeElement as HTMLElement).getAttribute("data-key"))
        solve(); assertTrue(session().alone); assertEquals(1, PracticeLog.session()!!.count(QuestionOutcome.ALONE))
    }

    @Test fun aWrongTechniqueOrARevealedOneCountsAsHelp() = lessons {
        recognise()
        val first = session().exercise.id
        press(wrongChoice()); press("learn-submit")
        assertContains(text("[data-key='learn-notice']"), "does not apply here")
        assertEquals("true", shown(wrongChoice())!!.getAttribute("aria-disabled"))
        assertTrue(review(first)!!.needsHelp)
        press(rightChoice()); press("learn-submit"); solve(); assertFalse(session().alone)
        press("session-next")
        press("session-tell"); assertContains(text("[data-key='learn-notice']"), "The technique is")
        solve(); assertFalse(session().alone)
        assertEquals(2, PracticeLog.session()!!.count(QuestionOutcome.HELPED))
    }

    // ----- My practice, and the game -----

    @Test fun myPracticeCountsByTechniqueAndRemembersThatItIsOpen() = lessons {
        assertContains(text(".learn-progress"), "Nothing practised yet")
        val exercises = LearnLibrary.practice("two-string-kite")
        app.startExercise(exercises[0], false); solve()
        app.startExercise(exercises[1], false); press("learn-reveal"); solve()
        date = date.plusDays(1)
        app.showLearn(LearnView.Guide)
        val summary = query(".learn-progress > .learn-counts")!!.querySelectorAll("li").asList().map { it.textContent }
        assertEquals(listOf("Tried: 2 of 96", "On your own: 1 of 96", "Due for review: 2"), summary.take(3)); assertEquals(4, summary.size)
        press("practice-details"); app.render()
        assertTrue(query(".learn-progress details")!!.hasAttribute("open"))
        assertContains(text(".learn-figures"), "Two-String Kite"); assertContains(text(".learn-figures"), "Tried: 2 of 6")
    }

    @Test fun aSessionLeavesTheGameAndItsStatisticsAlone() = lessons {
        app.leaveLearn()
        app.startNewGame(PuzzleDefinition(id = "easy_1", puzzleString = PUZZLE, difficulty = 12f, category = DifficultyCategory.EASY))
        app.selectedCell = 2; app.gameEngine.toggleCandidate(2, 1); app.saveCurrentState()
        now += 5_000
        app.openLearn()
        val before = everything(); val undo = app.gameEngine.getActionStack().size
        press("session-start"); now += 90_000; solve(); press("session-next"); answerWrongly(); press("learn-reveal"); press("session-skip")
        val after = everything().filterKeys { !it.startsWith("nice_sudoku_learn_") && !it.startsWith("nice_sudoku_practice_") }
        assertEquals(before, after)
        app.leaveLearn()
        assertEquals(5_000L, app.elapsedPlayTime()); assertEquals(undo, app.gameEngine.getActionStack().size); assertEquals(2, app.selectedCell)
        assertEquals(0, app.currentGame!!.hintCount); assertEquals(0, app.currentGame!!.mistakeCount)
    }
}
