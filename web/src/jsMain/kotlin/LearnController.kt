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
    /** An exercise. [mixed] means that the next one may be of another technique. */
    class Practice(val session: PracticeSession, val mixed: Boolean) : LearnView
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
    /** The game was being played when Learn was opened from it, so its clock starts again on return. */
    var resumesGame = false
    /** Where focus goes on return: the hint panel if that is where the player came from. */
    var returnFocus: String? = null
}

/**
 * Open Learn, at the entry or lesson of [technique] if given. A game in progress is saved and paused first, so no
 * time is counted meanwhile. A hint search in flight ends; hints on show stay for the return.
 */
internal fun SudokuApp.openLearn(technique: String? = null, fromHint: Boolean = false) {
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

/** One level up: from a lesson or exercise to the guide, from there to the game. */
internal fun SudokuApp.learnBack() {
    when (val view = learn.view) {
        LearnView.Guide -> leaveLearn()
        is LearnView.Lesson -> showLearn(LearnView.Guide, "lesson-${view.technique}")
        is LearnView.Practice -> showLearn(LearnView.Guide, if (view.mixed) "review" else "practise-${view.session.exercise.technique}")
    }
}

/**
 * Back to the game as it was: board, notes, selection, undo steps and hints. The clock only starts again if it was
 * running before. If another tab has played the puzzle meanwhile, its newer state is shown instead.
 */
internal fun SudokuApp.leaveLearn() {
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
internal fun SudokuApp.startExercise(exercise: Exercise, mixed: Boolean) =
    showLearn(LearnView.Practice(PracticeSession(exercise, LearnProgress.isFresh(exercise, today())), mixed), "learn-question")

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

private fun SudokuApp.tried(exercise: Exercise, change: (LearnProgress.Record) -> LearnProgress.Record = { it }) {
    val day = today().epochDay
    LearnProgress.update(exercise.id) { change(it).copy(triedOn = maxOf(day, it.triedOn ?: day)) }
}

internal fun SudokuApp.submitAnswer() {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    if (session.solved) return
    // Another tab may have revealed or attempted this exercise since we opened it.
    val verdict = session.submit(stillFresh = LearnProgress.isFresh(session.exercise, today()))
    if (verdict == Verdict.Correct) tried(session.exercise) { it.copy(alone = it.alone || session.alone, helped = it.helped || !session.alone) }
    else if (verdict != Verdict.Empty) tried(session.exercise)
    render()
    announce(verdictText(verdict, session))
}

internal fun SudokuApp.explainExercise() {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    session.explain()
    if (!session.solved) tried(session.exercise)
    render()
    announce(explanationText(session.exercise))
}

internal fun SudokuApp.revealAnswer() {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    session.reveal()
    if (!session.solved) tried(session.exercise)
    focusRequest = "learn-feedback"  // The button is gone now
    render()
    announce(moveText(session.exercise.answers.first(), session.exercise.places) + " " + localized("ui.feedback.revealed"))
}

/** A digit for the current cell: chosen as the answer, marked for removal, or released again. */
internal fun SudokuApp.chooseDigit(digit: Int) {
    val session = (learn.view as? LearnView.Practice)?.session ?: return
    if (session.solved) return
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
        "ArrowUp" -> (cell + 72) % 81
        "ArrowDown" -> (cell + 9) % 81
        "ArrowLeft" -> cell / 9 * 9 + (cell + 8) % 9
        "ArrowRight" -> cell / 9 * 9 + (cell % 9 + 1) % 9
        "Home" -> cell / 9 * 9
        "End" -> cell / 9 * 9 + 8
        "Enter" -> { submitAnswer(); return true }
        "Delete", "Backspace" -> { if (!session.solved) clearAnswer(cell); return true }
        else -> return false
    }
    learn.cursor = target
    render()
    return true
}

internal fun SudokuApp.requestLearnReset() {
    confirmRequest = ConfirmRequest(localized("ui.learn.resetTitle"), localized("ui.learn.resetMessage"), localized("ui.learn.reset")) {
        val done = LearnProgress.reset()
        render()
        if (done) showToast(localized("ui.learn.resetDone"))
    }
    render()
}
