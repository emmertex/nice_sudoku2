package domain.learn

import domain.CivilDate
import kotlinx.serialization.Serializable

/** Days until an exercise comes back after the first, second, third and every later independent success. */
val REVIEW_INTERVALS = listOf(1, 3, 7, 14)

/** What an attempt showed. */
enum class AttemptResult {
    /** Right at the first answer, without help, on a day the exercise had not been tried before. */
    ALONE,
    /** A wrong or incomplete answer was submitted, or something was explained or revealed first. */
    HELPED,
    /** Right without help, but already tried on the same day. That shows memory, not skill. */
    REPEATED
}

/**
 * When an exercise should come back. All dates are epoch days of the player's own calendar.
 *
 * @property stage how many independent successes in a row have lengthened the interval, at most one for each date
 * @property lastOn the last day with an attempt
 * @property advancedOn the last day on which [stage] rose, so that setting the clock back cannot repeat it
 * @property dueOn the first day on which a review makes sense. There is no last one
 * @property needsHelp the last attempt that counted was not independent
 */
@Serializable
data class ReviewState(
    val stage: Int = 0, val lastOn: Int, val dueOn: Int, val advancedOn: Int? = null, val needsHelp: Boolean = false
) {
    /**
     * Crossing the date line can turn the calendar back by a day. A record from further ahead was written with a wrong
     * clock: it must not lock the exercise away until that day comes.
     */
    fun isDue(today: CivilDate): Boolean = dueOn <= today.epochDay || lastOn > today.epochDay + 1
}

private fun interval(stage: Int) = REVIEW_INTERVALS[(stage - 1).coerceIn(REVIEW_INTERVALS.indices)]

/** The state after an attempt with [result] on [today]. Reporting the same attempt again changes nothing. */
fun reviewAfter(before: ReviewState?, result: AttemptResult, today: CivilDate): ReviewState {
    val day = today.epochDay
    return when (result) {
        AttemptResult.HELPED -> ReviewState(0, day, day + 1, before?.advancedOn, needsHelp = true)
        AttemptResult.ALONE -> when {
            before == null || day > before.lastOn && day != before.advancedOn -> {
                val stage = minOf((before?.stage ?: 0) + 1, REVIEW_INTERVALS.size)
                ReviewState(stage, day, day + interval(stage), day)
            }
            day == before.lastOn -> before
            else -> before.copy(lastOn = day, dueOn = day + interval(before.stage))
        }
        AttemptResult.REPEATED -> if (before == null || before.lastOn != day) (before ?: ReviewState(0, day, day)).copy(lastOn = day, dueOn = day + 1) else before
    }
}

// ---- Choosing the questions of a session ----

/** Why an exercise is suggested. The names are stored with an interrupted session. */
enum class Reason { HELPED, DUE, SAME_TECHNIQUE, NEW, START, EARLY }

data class Suggestion(val exercise: Exercise, val reason: Reason)

/** Where a player begins who has not learnt or practised anything here. */
val FIRST_TECHNIQUES = listOf("naked-single", "hidden-single")

/** The techniques to recommend from: those the player has met, and the next one in the guide. */
fun recommendedTechniques(met: Set<String>): Set<String> {
    val courses = TechniqueCatalog.courses.map { it.id }
    val known = courses.filter { it in met }
    return if (known.isEmpty()) FIRST_TECHNIQUES.toSet() else (known + listOfNotNull(courses.firstOrNull { it !in met })).toSet()
}

/**
 * Up to [size] different boards from [pool], in the order in which to ask them. What was tried today is left out, so
 * the list can be shorter than asked for, or empty.
 *
 * First comes what is due, above all what needed help, then unseen positions, those of a technique that needed help
 * before others. Each repetition of a technique counts against it, so that techniques vary where they can. If there is
 * an unseen position, at least one is included.
 *
 * @param chosen the player picked the techniques. Then positions that are not due yet may fill the gaps
 * @param tie decides between positions that are otherwise equal
 */
fun suggestExercises(
    pool: List<Exercise>, size: Int, today: CivilDate, chosen: Boolean, beginner: Boolean,
    review: (Exercise) -> ReviewState?, tie: (Exercise) -> Int
): List<Suggestion> {
    val states = pool.associateWith(review)
    val troubled = states.filterValues { it?.needsHelp == true }.keys.map { it.technique }.toSet()
    val waiting = pool.mapNotNull { exercise ->
        val state = states[exercise]
        when {
            state == null -> Suggestion(exercise, if (exercise.technique in troubled) Reason.SAME_TECHNIQUE else if (beginner) Reason.START else Reason.NEW)
            // Tomorrow's date means today, before a journey across the date line
            state.lastOn - today.epochDay in 0..1 -> null
            state.isDue(today) -> Suggestion(exercise, if (state.needsHelp) Reason.HELPED else Reason.DUE)
            chosen -> Suggestion(exercise, Reason.EARLY)
            else -> null
        }
    }
    val course = TechniqueCatalog.courses.mapIndexed { index, it -> it.id to index }.toMap()
    val order = compareBy<Suggestion>({ states[it.exercise]?.dueOn ?: 0 }, { course[it.exercise.technique] }, { tie(it.exercise) }, { it.exercise.id })
    val selected = mutableListOf<Suggestion>()
    fun next(from: List<Suggestion>) = from.filter { s -> selected.none { it.exercise.givens == s.exercise.givens } }.minWithOrNull(
        compareBy<Suggestion> { s -> RANK.getValue(s.reason) + 2 * selected.count { it.exercise.technique == s.exercise.technique } }.then(order))
    while (selected.size < size) selected += next(waiting) ?: break
    val unseen = setOf(Reason.SAME_TECHNIQUE, Reason.NEW, Reason.START)
    if (selected.size > 1 && selected.none { it.reason in unseen }) next(waiting.filter { it.reason in unseen })?.let { selected[selected.lastIndex] = it }
    return apart(selected)
}

private val RANK = mapOf(Reason.HELPED to 0, Reason.DUE to 1, Reason.SAME_TECHNIQUE to 2, Reason.NEW to 3, Reason.START to 3, Reason.EARLY to 12)

/** The same questions, with those of one technique not next to each other where that is possible. */
private fun apart(questions: List<Suggestion>): List<Suggestion> {
    val left = questions.toMutableList()
    val result = mutableListOf<Suggestion>()
    while (left.isNotEmpty()) {
        val crowded = left.groupingBy { it.exercise.technique }.eachCount().maxOf { it.value } > (left.size + 1) / 2
        val before = result.lastOrNull()?.exercise?.technique
        // The technique with most questions left goes first once it would otherwise end up alone
        val most = left.groupBy { it.exercise.technique }.maxBy { it.value.size }.key
        val index = left.indexOfFirst { it.exercise.technique != before && (!crowded || it.exercise.technique == most) }
        result += left.removeAt(if (index >= 0) index else left.indexOfFirst { it.exercise.technique != before }.coerceAtLeast(0))
    }
    return result
}

/** Decides ties in an order that looks random, but is the same all day and on every device. */
fun dayTie(today: CivilDate): (Exercise) -> Int = { exercise ->
    "${today.epochDay}/${exercise.id}".fold(-2128831035) { hash, char -> (hash xor char.code) * 16777619 }
}

// ---- A session ----

/** How a question of a session ended. The names are stored. */
enum class QuestionOutcome { ALONE, HELPED, SKIPPED }

@Serializable
data class RoundItem(val exercise: String, val reason: Reason, val outcome: QuestionOutcome? = null)

/**
 * A practice session of a few questions, as it is stored to be resumed.
 *
 * @property id tells one session from another, also in a second tab
 * @property generation of the learning progress it belongs to: a reset ends it
 * @property recognition whether the technique has to be recognised before the move is asked for
 */
@Serializable
data class PracticeRound(val id: String, val generation: Int, val recognition: Boolean, val items: List<RoundItem>, val version: Int = 1) {
    /** The first question without an outcome, or null if there is none left. */
    val open: Int? get() = items.indexOfFirst { it.outcome == null }.takeIf { it >= 0 }
    fun count(outcome: QuestionOutcome): Int = items.count { it.outcome == outcome }

    /** With the [outcome] of [exercise]. A question has one outcome, and the first one stays. */
    fun answered(exercise: String, outcome: QuestionOutcome): PracticeRound =
        copy(items = items.map { if (it.exercise == exercise && it.outcome == null) it.copy(outcome = outcome) else it })

    /** This session with what [other], a copy of it from elsewhere, knows in addition. */
    fun with(other: PracticeRound): PracticeRound = other.items.fold(this) { round, item -> item.outcome?.let { round.answered(item.exercise, it) } ?: round }
}

/** The lesson to look at after a session: of the first technique that needed help, or the first one not viewed yet. */
fun suggestedLesson(round: PracticeRound, viewed: Set<String>): String? =
    round.items.firstOrNull { it.outcome == QuestionOutcome.HELPED }?.exercise?.substringBefore('/')
        ?: TechniqueCatalog.courses.map { it.id }.firstOrNull { it !in viewed }

// ---- Recognising a technique ----

/** Whether [pattern] has anything to do with what the question of an exercise names. */
private fun concerns(pattern: Pattern, scope: ExerciseScope): Boolean {
    scope.digit?.let { return it in pattern.digits }
    val house = scope.house?.house ?: return true
    return house in pattern.houses || house in pattern.covers || house.cells.containsAll(pattern.cells) || pattern.effects.any { it.cell in house.cells }
}

/**
 * Techniques to choose from when [exercise] asks which one applies, in the order of the guide. Exactly one is right:
 * the others have nothing on this board, not even a borderline case, that concerns the house or digit in question.
 */
fun recognitionChoices(exercise: Exercise, count: Int = 4): List<String> {
    val at = exercise.position()
    val own = TechniqueCatalog.byId(exercise.technique)!!
    fun byDigit(entry: TechniqueEntry) = entry.family in setOf(Family.WINGS, Family.FISH, Family.SINGLE_DIGIT)
    val courses = TechniqueCatalog.courses
    val others = courses.filter { it.id != own.id }
        // Lookalikes first: those that are asked for in the same way, then relatives, then neighbours in the guide
        .sortedWith(compareBy({ byDigit(it) != byDigit(own) }, { it.family != own.family }, { kotlin.math.abs(courses.indexOf(it) - courses.indexOf(own)) }))
        .asSequence().filter { entry -> PatternFinder.present(entry.id, at).none { concerns(it, exercise.scope) } }
        .take(count - 1).toList()
    return courses.filter { it == own || it in others }.map { it.id }
}

/**
 * The review state of an exercise, together with what its learning record says. Version 1.7 keeps only that record, and
 * keeps writing it after a rollback, without saying how an attempt went. So nothing is assumed about an attempt found
 * only there, except its date: the exercise is offered again from the next day on.
 *
 * @param triedOn the last day in the learning record
 * @param alone whether that record knows an independent success, on whatever day
 */
fun knownReview(state: ReviewState?, triedOn: Int?, alone: Boolean): ReviewState? = when {
    triedOn == null -> state
    state == null -> ReviewState(0, triedOn, triedOn + 1, needsHelp = !alone)
    triedOn > state.lastOn -> state.copy(lastOn = triedOn, dueOn = minOf(state.dueOn, triedOn + 1))
    else -> state
}
