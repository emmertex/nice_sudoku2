import domain.DailySchedule
import domain.SavedGameState
import domain.learn.*
import domain.resultId
import domain.review.*
import domain.sourceOf
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.asList

/** How much of a moment is on show. Each stage adds one thing, and only [MOVE] names the move. */
internal enum class ReviewStage { QUESTION, AREA, PATTERN, WHY, MOVE }

/**
 * Everything the review screen remembers. The board on show is made from the timeline alone: the engine, the open
 * game and its clock are not involved, and looking around stores nothing.
 */
internal class SolveReview {
    var replay: Replay? = null
    var coach: Coach? = null
    /** Null while the game is being looked through. */
    var moments: List<Moment>? = null
    var position = 0
    var navigated = false
    /** The moment on show, as an index of [moments]. Null while just going through the moves. */
    var moment: Int? = null
    var stage = ReviewStage.QUESTION
    var cursor = 40
    /** Opened from the dialog of the finished game, and not from Progress. */
    var fromGame = false
    /** That dialog is open again, with focus where the player left it. */
    var returned = false

    val current: Moment? get() = moment?.let { moments?.getOrNull(it) }
}

/** The review of the game on screen, if it has just been or was once recorded. */
internal fun reviewOf(game: SavedGameState): Replay? = ReviewStore.find(resultId(game.puzzleId, game.attempt))

/** Look back at the solve [id]. The game that is open stays closed to the clock and to every key. */
internal fun SudokuApp.openReview(id: String) {
    val replay = ReviewStore.find(id)
    if (replay == null) {
        // Deleted or replaced in another tab since the list was drawn
        render()
        showToast(localized("ui.replay.gone"))
        return
    }
    val fromGame = currentScreen == AppScreen.GAME
    if (fromGame) prepareLeaveGameScreen()
    showCompletionModal = false
    focusReturns.clear()
    val coach = Coach(replay)
    review = SolveReview().also { it.replay = replay; it.coach = coach; it.fromGame = fromGame }
    currentScreen = AppScreen.REVIEW
    focusRequest = "review-heading"
    render()
    LearnLibrary.load { redrawReview() }
    window.setTimeout({ lookFurther(coach) }, 0)
}

private const val SLICE_MS = 12

/** Go on looking for moments, a little at a time so that nothing on the screen has to wait. */
private fun SudokuApp.lookFurther(coach: Coach) {
    if (review.coach !== coach) return
    val start = clock()
    var more = true
    while (more && clock() - start < SLICE_MS) more = coach.work()
    if (more) window.setTimeout({ lookFurther(coach) }, 0) else foundMoments(coach)
}

/** Open the first moment, unless the player has begun to look around. */
private fun SudokuApp.foundMoments(coach: Coach) {
    review.moments = coach.moments
    if (currentScreen != AppScreen.REVIEW) return
    if (coach.moments.isNotEmpty() && !review.navigated) {
        review.moment = 0
        review.position = coach.moments[0].position
    }
    redrawReview()
    announce(if (coach.moments.isEmpty()) noMomentsText() else localizedCount("ui.replay.found", coach.moments.size))
}

/** Redraw for something that has arrived, but not between the press and the release of a button: the click would be lost. */
private fun SudokuApp.redrawReview() {
    if (currentScreen != AppScreen.REVIEW) return
    if (pressing) window.setTimeout({ redrawReview() }, 80) else render()
}

/** Back to where the review was opened: the finished game with its dialog, or the list under Progress. */
internal fun SudokuApp.leaveReview() {
    val id = review.replay?.timeline?.id
    val fromGame = review.fromGame
    review = SolveReview()
    if (fromGame && currentGame?.isCompleted == true) {
        review.returned = true
        showCompletionModal = true
        returnToGame()
    } else {
        focusRequest = if (id != null && ReviewStore.find(id) != null) "review-$id" else "reviews"
        currentScreen = AppScreen.PROGRESS
        render()
    }
}

/** Walk to [position]. That leaves the moment on show, which can be opened again from the list. */
internal fun SudokuApp.showPosition(position: Int) {
    val replay = review.replay ?: return
    review.navigated = true
    review.position = position.coerceIn(0, replay.steps.size)
    review.moment = null
    render()
    announce(listOf(positionText(replay), nextText(replay, review.position)).joinToString(". "))
}

internal fun SudokuApp.showMoment(index: Int) {
    val moment = review.moments?.getOrNull(index) ?: return
    review.moment = index
    review.position = moment.position
    review.stage = ReviewStage.QUESTION
    focusRequest = "review-text"
    render()
}

internal fun SudokuApp.showReviewStage(stage: ReviewStage) {
    val moment = review.current ?: return
    review.stage = stage
    // The text is not there yet if the lessons could not be loaded before
    LearnLibrary.load { redrawReview() }
    render()
    announce(stageTitle(stage) + ". " + stageText(moment, stage))
}

internal fun SudokuApp.requestDeleteReview() {
    val id = review.replay?.timeline?.id ?: return
    confirmRequest = ConfirmRequest(localized("ui.replay.deleteTitle"), localized("ui.replay.deleteMessage"), localized("ui.replay.delete")) {
        ReviewStore.delete(id)
        leaveReview()
        showToast(localized("ui.replay.deleted"))
    }
    render()
}

internal fun SudokuApp.requestDeleteReviews() {
    confirmRequest = ConfirmRequest(localized("ui.replay.deleteAllTitle"), localized("ui.replay.deleteMessage"), localized("ui.replay.deleteAll")) {
        ReviewStore.deleteAll()
        focusRequest = "reviews"
        render()
        showToast(localized("ui.replay.deleted"))
    }
    render()
}

// ----- To Learn and back -----

/** Open the lesson of [technique]. Whatever is done in Learn, the way back leads to this moment. */
internal fun SudokuApp.lessonFromReview(technique: String) = visitLearn("review-lesson") { showLearn(LearnView.Lesson(technique)) }

/**
 * Practise [technique] in a session of its own. A session that was left unfinished, here or in another tab, is not
 * replaced: the player is taken to it instead.
 */
internal fun SudokuApp.practiseFromReview(technique: String) {
    val plan = PracticePlan(size = PracticePlan.SIZES.first(), source = PracticeSource.TECHNIQUES, techniques = setOf(technique))
    when {
        PracticeLog.session() != null -> {
            visitLearn("review-practise") { showLearn(LearnView.Guide, "session-resume") }
            showToast(localized("ui.replay.unfinished"))
        }
        !LearnLibrary.ready -> {
            LearnLibrary.load { redrawReview() }
            showToast(localized(if (LearnLibrary.failed) "ui.learn.unavailable" else "ui.learn.loading"))
        }
        plannedQuestions(plan).isEmpty() -> showToast(localized("ui.practice.none"))
        else -> visitLearn("review-practise") { startSession(plan) }
    }
}

private fun SudokuApp.visitLearn(returnFocus: String, open: () -> Unit) {
    learn.resumesGame = false
    learn.returnFocus = returnFocus
    learn.fromReview = true
    learn.query = ""
    currentScreen = AppScreen.LEARN
    open()
}

/** From Learn back to the same position and stage. */
internal fun SudokuApp.returnToReview() {
    focusRequest = learn.returnFocus
    learn.fromReview = false
    learn.returnFocus = null
    learn.view = LearnView.Guide
    currentScreen = AppScreen.REVIEW
    render()
}

// ----- Keys -----

/** Keys on the review screen. Only the board has any; none of those that play the game do anything here. */
internal fun SudokuApp.handleReviewKey(key: String, modified: Boolean): Boolean {
    if (modified || review.replay == null) return false
    val focused = document.activeElement?.takeIf { it.classList.contains("cell") } ?: return false
    document.querySelectorAll(".learn-board .cell").asList().indexOf(focused).takeIf { it >= 0 }?.let { review.cursor = it }
    when (key) {
        "PageUp" -> showPosition(review.position - 1)
        "PageDown" -> showPosition(review.position + 1)
        else -> {
            review.cursor = movedCursor(review.cursor, key) ?: return false
            render()
        }
    }
    return true
}

/** Where a key leads in a board that is moved through cell by cell. Null for all other keys. */
internal fun movedCursor(cell: Int, key: String): Int? = when (key) {
    "ArrowUp" -> (cell + 72) % 81
    "ArrowDown" -> (cell + 9) % 81
    "ArrowLeft" -> cell / 9 * 9 + (cell + 8) % 9
    "ArrowRight" -> cell / 9 * 9 + (cell % 9 + 1) % 9
    "Home" -> cell / 9 * 9
    "End" -> cell / 9 * 9 + 8
    else -> null
}

// ----- Words -----

/** The puzzle a timeline belongs to, also when its save has been deleted. */
internal fun puzzleName(timeline: Timeline): String {
    val save = timeline.id.substringBeforeLast('#')
    return puzzleName(DailySchedule.dateOf(save)?.toString(), sourceOf(save, timeline.category), timeline.boardId, timeline.category, timeline.title)
}

internal fun attemptText(timeline: Timeline): String = localized("ui.replay.attempt", "number" to (timeline.id.substringAfterLast('#').toIntOrNull() ?: 0) + 1)

internal fun SudokuApp.positionText(replay: Replay): String = localized("ui.replay.position", "number" to review.position, "total" to replay.steps.size)

internal fun SudokuApp.noMomentsText(): String = localized(if (review.coach?.usable == false) "ui.replay.notUnique" else "ui.replay.none")

/** What the player did in [step], in plain words. */
internal fun stepText(step: Step): String {
    if (step.kind == EventKind.NOTES_RESET) return localized("ui.replay.did.notesReset")
    fun marks(change: (before: Set<Int>, after: Set<Int>) -> Set<Int>) = step.changes.filter { it.before < Board.FILLED && it.after < Board.FILLED }
        .flatMap { c -> change(Board.maskDigits(c.before), Board.maskDigits(c.after)).map { Mark(c.cell, it) } }
    fun entries(all: List<Pair<Int, Int>>) = all.map { (cell, digit) -> Mark(cell, digit) }
    return listOfNotNull(
        when (step.kind) {
            EventKind.UNDO -> localized("ui.replay.did.undo")
            EventKind.HINT_APPLIED -> localized("ui.replay.did.hint")
            else -> null
        },
        *listOf("entered" to entries(step.placed), "erased" to entries(step.removed), "crossedOut" to marks { before, after -> after - before },
            "restored" to marks { before, after -> before - after })
            .map { (key, all) -> if (all.isEmpty()) null else localized("ui.replay.did.$key", "value" to markList(all)) }.toTypedArray()
    ).joinToString(" ")
}

/** What came after [position]. */
internal fun nextText(replay: Replay, position: Int): String = replay.steps.getOrNull(position)?.let(::stepText)
    ?: localized(if (replay.timeline.cut) "ui.replay.cutHere" else "ui.replay.solved")

/** Why a moment was chosen: only what the timeline shows. */
internal fun reasonText(moment: Moment, replay: Replay): String = when (moment.reason) {
    MomentReason.HINT -> localized(if (moment.position to EventKind.HINT_SHOWN in replay.hints) "ui.replay.why.hint" else "ui.replay.why.hintNone")
    MomentReason.CORRECTION -> localized("ui.replay.why.correction", "cell" to cellRef(moment.corrected!!))
    MomentReason.AVAILABLE -> localized("ui.replay.why.available")
}

internal fun stageTitle(stage: ReviewStage): String = localized(when (stage) {
    ReviewStage.QUESTION -> "ui.replay.question"
    ReviewStage.AREA -> "ui.progressive.area"
    ReviewStage.PATTERN -> "ui.progressive.pattern"
    ReviewStage.WHY -> "ui.learn.stepWhy"
    ReviewStage.MOVE -> "ui.progressive.move"
})

internal fun stageText(moment: Moment, stage: ReviewStage): String {
    val pattern = moment.pattern
    return when (stage) {
        ReviewStage.QUESTION -> askText(pattern.technique, moment.house, pattern.digits.last())
        ReviewStage.AREA -> moment.house?.let { localized("ui.progressive.areaText", "house" to houseName(it)) } ?: localized("ui.progressive.wholeBoard")
        ReviewStage.PATTERN -> patternText(pattern, moment.at, guarded = true)
        ReviewStage.WHY -> listOf(patternText(pattern, moment.at),
            if (LearnLibrary.ready) filled(LearnLibrary.text("lessons.${pattern.technique}.why"), patternValues(pattern, moment.at))
            else localized(if (LearnLibrary.failed) "ui.learn.unavailable" else "ui.learn.loading")).joinToString(" ")
        ReviewStage.MOVE -> moveText(pattern.placements, pattern.eliminations)
    }
}
