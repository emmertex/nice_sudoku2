import domain.SavedGameState
import domain.learn.*
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.asList

/** The parts of the Learn screen. */
internal sealed interface LearnView {
    /** The list of techniques. */
    data object Guide : LearnView
    /** The worked example of a technique, at one of [LESSON_STEPS]. */
    data class Lesson(val technique: String, val step: Int = 0) : LearnView
    /**
     * An exercise. [mixed] means that the next one may be of another technique, and [question] that it belongs to a
     * practice session. [generation] is that of the learning progress when it was opened: after a reset, an answer that
     * was begun before must not count.
     */
    class Practice(val session: PracticeSession, val mixed: Boolean, val question: Question? = null, val generation: Int = LearnProgress.generation()) : LearnView
    /** Where a practice session is put together. */
    data object Setup : LearnView
    /** The result of a finished session. */
    class Summary(val round: PracticeRound) : LearnView
}

/** Question [index] of [round]. [stored] is false if the browser refused to store the session, which then lives in this tab only. */
internal class Question(var round: PracticeRound, val index: Int, var stored: Boolean) {
    val item: RoundItem get() = round.items[index]
}

internal enum class PracticeSource { RECOMMENDED, FAMILY, TECHNIQUES }

/** The choices for the next practice session. They last until the page is closed. */
internal data class PracticePlan(
    val size: Int = 5, val source: PracticeSource = PracticeSource.RECOMMENDED, val family: Family = Family.SINGLES,
    val techniques: Set<String> = emptySet(), val recognition: Boolean = false
) {
    companion object { val SIZES = listOf(3, 5, 10) }
}

internal enum class LessonStep { LOOK, PATTERN, WHY, TRAP, MOVE }

/**
 * Everything the Learn screen remembers. It has its own cell cursor and answer, and never touches the engine, the
 * selection or the save of the game: those stay exactly as they were.
 */
internal class LearnState {
    var view: LearnView = LearnView.Guide
    var query = ""
    var cursor = 0
    var plan = PracticePlan()
    /** The details of My practice are open. */
    var detailsOpen = false
    /** The game was being played when Learn was opened from it, so its clock starts again on return. */
    var resumesGame = false
    /** Opened from a review, so every way back leads there. */
    var fromReview = false
    /** What came of the last choice of a technique. */
    var notice: String? = null
    /** Where focus goes on return: the hint panel if that is where the player came from. */
    var returnFocus: String? = null
}

/**
 * Open Learn, at the entry or lesson of [technique] if given. A game in progress is saved and paused first, so no
 * time is counted meanwhile. A hint search in flight ends; hints on show stay for the return.
 */
internal fun SudokuApp.openLearn(technique: String? = null, fromHint: Boolean = false) {
    if (currentScreen != AppScreen.LEARN) learn.fromReview = false
    if (currentScreen == AppScreen.GAME) {
        learn.resumesGame = trackPlayTime && !isPaused && currentGame != null && !isGameCompleted()
        learn.returnFocus = if (fromHint) "hints" else null
        prepareLeaveGameScreen()
    } else if (currentScreen != AppScreen.LEARN) {
        learn.resumesGame = false
        learn.returnFocus = null
    }
    closeHelp()
    currentScreen = AppScreen.LEARN
    learn.query = ""
    val entry = technique?.let { TechniqueCatalog.byId(it) }
    showLearn(if (entry?.course == true) LearnView.Lesson(entry.id) else LearnView.Guide, entry?.takeIf { !it.course }?.let { "technique-${it.id}" })
}

private fun SudokuApp.closeHelp() {
    showHelpModal = false
    showButtonHelpModal = false
    focusReturns.clear()
}

/** Show a part of Learn, with focus at its heading or at the control [focus]. */
internal fun SudokuApp.showLearn(view: LearnView, focus: String? = null) {
    learn.view = view
    if (view is LearnView.Practice) learn.cursor = view.session.exercise.scope.house?.house?.cells?.first() ?: 40
    LearnLibrary.load { if (currentScreen == AppScreen.LEARN) render() }
    focusRequest = focus ?: "learn-heading"
    render()
    if (focus != null) (document.activeElement as? HTMLElement)?.asDynamic()?.scrollIntoView(js("({ block: 'center' })"))
}

/** One level up: from a lesson or exercise to the guide, from there to the game. A visit from a review ends at once. */
internal fun SudokuApp.learnBack() {
    if (learn.fromReview) return returnToReview()
    when (val view = learn.view) {
        LearnView.Guide -> leaveLearn()
        is LearnView.Lesson -> showLearn(LearnView.Guide, "lesson-${view.technique}")
        LearnView.Setup -> showLearn(LearnView.Guide, "session-options")
        is LearnView.Summary -> showLearn(LearnView.Guide, "session-start")
        is LearnView.Practice -> showLearn(LearnView.Guide, if (view.question != null) "session-resume" else if (view.mixed) "review" else "practise-${view.session.exercise.technique}")
    }
}

/**
 * Back to the game as it was: board, notes, selection, undo steps and hints. The clock only starts again if it was
 * running before. If another tab has played the puzzle meanwhile, its newer state is shown instead.
 */
internal fun SudokuApp.leaveLearn() {
    if (learn.fromReview) return returnToReview()
    val resumes = learn.resumesGame && isPaused
    val focus = learn.returnFocus
    learn.resumesGame = false
    learn.returnFocus = null
    learn.view = LearnView.Guide
    currentScreen = AppScreen.GAME
    val newer: SavedGameState? = if (trackPlayTime) null else newerSave()
    when {
        resumes -> resumeGame()
        newer != null -> resumeGame(newer)
        else -> returnToGame()
    }
    if (focus != null && showHints && !isPaused) {
        focusRequest = focus
        render()
    }
}

internal fun SudokuApp.showLessonStep(step: Int) {
    val view = learn.view as? LearnView.Lesson ?: return
    if (step !in LessonStep.entries.indices) return
    learn.view = view.copy(step = step)
    // Only a player who has seen the whole example has viewed it
    if (step == LessonStep.entries.lastIndex) LearnProgress.update("${view.technique}/${Exercise.EXAMPLE}") { it.copy(viewed = true) }
    render()
    LearnLibrary.example(view.technique)?.let { announce(lessonStepTitle(LessonStep.entries[step]) + ". " + lessonStepText(it, LessonStep.entries[step])) }
}

/** Start [exercise] with an empty answer. */
internal fun SudokuApp.startExercise(exercise: Exercise, mixed: Boolean) {
    learn.notice = null
    showLearn(LearnView.Practice(PracticeSession(exercise, LearnProgress.isFresh(exercise, today())), mixed), "learn-question")
}

/** An exercise of [technique]: the one not yet solved alone that has waited longest. */
internal fun SudokuApp.practise(technique: String) {
    val records = LearnProgress.load()
    nextExercise(LearnLibrary.practice(technique), currentExercise(), records::history)?.let { startExercise(it, mixed = false) }
}

/** The exercises of all techniques that the player has met in Learn. */
internal fun reviewPool(records: LearnProgress.Records): List<Exercise> =
    LearnLibrary.exercises.filter { !it.isExample && records.known(it.technique) }

internal fun SudokuApp.reviewMixed() {
    val records = LearnProgress.load()
    nextExercise(reviewPool(records), currentExercise(), records::history, mixed = true, random = { kotlin.random.Random.nextInt(it) })
        ?.let { startExercise(it, mixed = true) }
}

private fun SudokuApp.currentExercise(): Exercise? = (learn.view as? LearnView.Practice)?.session?.exercise

internal fun SudokuApp.anotherExercise() {
    val view = learn.view as? LearnView.Practice ?: return
    if (view.mixed) reviewMixed() else practise(view.session.exercise.technique)
}

/** The current exercise from the beginning. Having been tried today, it no longer counts as solved alone. */
internal fun SudokuApp.retryExercise() {
    val view = learn.view as? LearnView.Practice ?: return
    startExercise(view.session.exercise, view.mixed)
}

/**
 * Record an attempt with [result], once, and say whether that was possible. The records are read again first, because
 * another tab may have changed them. After a reset there, an exercise that was opened before is no longer recorded.
 */
private fun SudokuApp.recordAttempt(view: LearnView.Practice, result: AttemptResult, change: (LearnProgress.Record) -> LearnProgress.Record = { it }): Boolean {
    if (LearnProgress.generation() != view.generation) {
        showToast(localized("ui.practice.resetElsewhere"))
        return false
    }
    val id = view.session.exercise.id
    val day = today().epochDay
    val review = reviewAfter(PracticeLog.load().of(id), result, today())
    // A date from far ahead was written with a wrong clock. One day ahead can be a journey
    LearnProgress.update(id) { change(it).copy(triedOn = it.triedOn?.takeIf { last -> last in day..day + 1 } ?: day) }
    PracticeLog.record(id, review, view.generation)
    return true
}

private fun SudokuApp.helped(view: LearnView.Practice) {
    if (!view.session.solved) recordAttempt(view, AttemptResult.HELPED)
}

internal fun SudokuApp.submitAnswer() {
    val view = learn.view as? LearnView.Practice ?: return
    val session = view.session
    if (session.solved || !stillOpen(view)) return
    if (!session.identified) return submitTechnique(view)
    // Another tab may have revealed or attempted this exercise since we opened it.
    val verdict = session.submit(stillFresh = LearnProgress.isFresh(session.exercise, today()))
    if (verdict == Verdict.Correct) {
        val recorded = recordAttempt(view, session.result!!) { it.copy(alone = it.alone || session.alone, helped = it.helped || !session.alone) }
        if (recorded) settle(view, if (session.alone) QuestionOutcome.ALONE else QuestionOutcome.HELPED)
        // The buttons for answering are gone now
        focusRequest = if (view.question != null && !inGrid()) "learn-feedback" else null
    } else if (verdict != Verdict.Empty) helped(view)
    render()
    announce(verdictText(verdict, session))
}

/** Submit the technique the player has recognised. */
private fun SudokuApp.submitTechnique(view: LearnView.Practice) {
    val session = view.session
    val chosen = session.choice
    val message = when (session.identify()) {
        null -> localized("ui.practice.pickFirst")
        true -> { focusRequest = "learn-question"; identifiedText(session) }
        false -> { helped(view); localized("ui.practice.notThis", "technique" to techniqueName(chosen!!)) }
    }
    learn.notice = message
    render()
    announce(message)
}

internal fun SudokuApp.chooseTechnique(technique: String) {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    session.choose(technique)
    learn.notice = null
    render()
}

internal fun SudokuApp.revealTechnique() {
    val view = learn.view as? LearnView.Practice ?: return
    if (view.session.identified || !stillOpen(view)) return
    view.session.tell()
    helped(view)
    learn.notice = identifiedText(view.session)
    focusRequest = "learn-question"
    render()
    announce(learn.notice!!)
}

internal fun SudokuApp.explainExercise() {
    val view = learn.view as? LearnView.Practice ?: return
    if (!view.session.solved && !stillOpen(view)) return
    view.session.explain()
    helped(view)
    render()
    announce(explanationText(view.session.exercise))
}

internal fun SudokuApp.revealAnswer() {
    val view = learn.view as? LearnView.Practice ?: return
    val session = view.session
    if (!session.solved && !stillOpen(view)) return
    session.reveal()
    helped(view)
    focusRequest = "learn-feedback"  // The button is gone now
    render()
    announce(moveText(session.exercise.answers.first(), session.exercise.places) + " " + localized("ui.feedback.revealed"))
}

// ---- Practice sessions ----

/** What [plan] would ask today. */
internal fun SudokuApp.plannedQuestions(plan: PracticePlan): List<Suggestion> {
    val records = LearnProgress.load()
    val reviews = PracticeLog.load(records)
    val met = metTechniques(records)
    val techniques = when (plan.source) {
        PracticeSource.RECOMMENDED -> recommendedTechniques(met)
        PracticeSource.FAMILY -> TechniqueCatalog.courses.filter { it.family == plan.family }.map { it.id }.toSet()
        PracticeSource.TECHNIQUES -> plan.techniques
    }
    val recommended = plan.source == PracticeSource.RECOMMENDED
    return suggestExercises(LearnLibrary.exercises.filter { !it.isExample && it.technique in techniques }, plan.size, today(),
        chosen = !recommended, beginner = recommended && met.isEmpty(), reviews::of, dayTie(today()))
}

/** Techniques whose example was seen to the end or that were practised. It says where the player has been, not how well it went. */
internal fun metTechniques(records: LearnProgress.Records): Set<String> =
    records.byId.values.filter { it.viewed || it.alone || it.helped || it.triedOn != null }.map { it.id.substringBefore('/') }.toSet()

internal fun SudokuApp.startSession(plan: PracticePlan = learn.plan) {
    if (PracticeLog.session() != null) return showLearn(LearnView.Guide)
    val questions = plannedQuestions(plan)
    if (questions.isEmpty()) return showLearn(LearnView.Setup)
    val id = "${clock()}-${kotlin.random.Random.nextInt(1_000_000)}"
    val round = PracticeRound(id, LearnProgress.generation(), plan.recognition, questions.map { RoundItem(it.exercise.id, it.reason) })
    ask(round, PracticeLog.save(round))
}

internal fun SudokuApp.resumeSession() {
    val round = PracticeLog.session() ?: return showLearn(LearnView.Guide)
    ask(round, stored = true)
}

internal fun SudokuApp.discardSession(id: String) {
    if (PracticeLog.session()?.id != id) return showLearn(LearnView.Guide)
    PracticeLog.discard(id)
    focusRequest = "session-start"
    render()
    announce(localized("ui.practice.discarded"))
}

/** Show the first question of [round] that is open, or the summary if there is none. */
private fun SudokuApp.ask(round: PracticeRound, stored: Boolean) {
    learn.notice = null
    val index = round.open
    if (index == null) {
        PracticeLog.discard(round.id)
        return showLearn(LearnView.Summary(round))
    }
    val exercise = LearnLibrary.byId(round.items[index].exercise)
        // From a later version that was rolled back
        ?: return ask(round.answered(round.items[index].exercise, QuestionOutcome.SKIPPED), stored)
    showLearn(LearnView.Practice(PracticeSession(exercise, LearnProgress.isFresh(exercise, today()), if (round.recognition) recognitionChoices(exercise) else emptyList()),
        mixed = true, Question(round, index, stored), round.generation), "learn-question")
}

/**
 * Whether the question on show can still be answered. If another tab has ended the session, or has answered this
 * question, nothing is recorded, and the player is taken to where the session stands now.
 */
private fun SudokuApp.stillOpen(view: LearnView.Practice): Boolean {
    val question = view.question ?: return true
    if (question.stored || LearnProgress.generation() != view.generation) {
        val now = PracticeLog.session()
        if (now == null || now.id != question.round.id) {
            showLearn(LearnView.Guide)
            showToast(localized("ui.practice.ended"))
            return false
        }
        question.round = question.round.with(now)
    }
    if (question.item.outcome == null) return true
    ask(question.round, question.stored)
    showToast(localized("ui.practice.answeredElsewhere"))
    return false
}

/** Note how the question on show ended. Only the first outcome counts. */
private fun settle(view: LearnView.Practice, outcome: QuestionOutcome) {
    val question = view.question ?: return
    question.round = question.round.answered(question.item.exercise, outcome)
    // One that could not be stored before must not replace a session that another tab has started since
    if (!question.stored && PracticeLog.session().let { it != null && it.id != question.round.id }) return
    question.stored = PracticeLog.save(question.round)
}

/** Go on after an answered question, or leave the one on show without an answer. */
internal fun SudokuApp.nextQuestion() {
    val view = learn.view as? LearnView.Practice ?: return
    val question = view.question ?: return
    if (question.item.outcome == null) {
        if (!stillOpen(view)) return
        settle(view, if (view.session.revealed) QuestionOutcome.HELPED else QuestionOutcome.SKIPPED)
    } else PracticeLog.session()?.takeIf { it.id == question.round.id }?.let { question.round = question.round.with(it) }
    ask(question.round, question.stored)
}

/** A digit for the current cell: chosen as the answer, marked for removal, or released again. */
internal fun SudokuApp.chooseDigit(digit: Int) {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    if (session.solved || !session.identified) return
    val cell = learn.cursor
    if (!session.toggle(Mark(cell, digit))) {
        showToast(if (session.exercise.values[cell] != '0') localized("ui.feedback.filled")
            else localized("ui.feedback.noCandidate", "digit" to digit, "cell" to cellRef(cell)))
        return
    }
    render()
    // In the grid, the new name of the focused cell is read
    if (!inGrid()) announce(answerText(session))
}

internal fun SudokuApp.undoAnswer() {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    if (!session.canUndo) return
    session.undo()
    render()
    announce(answerText(session))
}

internal fun SudokuApp.clearAnswer(cell: Int? = null) {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    session.clear(cell)
    render()
    announce(answerText(session))
}

private fun inGrid() = document.activeElement?.classList?.contains("cell") == true

/** Keys in Learn. Text fields never get here, and buttons handle Enter and Space themselves. */
internal fun SudokuApp.handleLearnKey(key: String, command: Boolean, shift: Boolean, alt: Boolean): Boolean {
    val session = (learn.view as? LearnView.Practice)?.session ?: return false
    if (alt) return false
    if (command) {
        if (key.lowercase() != "z" || shift) return false
        undoAnswer()
        return true
    }
    // Direct focus (including assistive technology) can move without an arrow or click.
    val focused = document.activeElement?.takeIf { it.classList.contains("cell") }
    if (focused != null) document.querySelectorAll(".learn-board .cell").asList().indexOf(focused)
        .takeIf { it >= 0 }?.let { learn.cursor = it }
    if (key.length == 1 && key[0] in '1'..'9') {
        chooseDigit(key.toInt())
        return true
    }
    if (focused == null) return false
    val cell = learn.cursor
    val target = when (key) {
        "Enter" -> { submitAnswer(); return true }
        "Delete", "Backspace" -> { if (!session.solved) clearAnswer(cell); return true }
        else -> movedCursor(cell, key) ?: return false
    }
    learn.cursor = target
    render()
    return true
}

internal fun SudokuApp.requestLearnReset() {
    confirmRequest = ConfirmRequest(localized("ui.learn.resetTitle"), localized("ui.learn.resetMessage") + " " + localized("ui.practice.resetAlso"), localized("ui.learn.reset")) {
        val done = LearnProgress.reset()
        render()
        if (done) showToast(localized("ui.learn.resetDone"))
    }
    render()
}
