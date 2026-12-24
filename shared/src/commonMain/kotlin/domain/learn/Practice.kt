package domain.learn

/** What a submitted answer deserves to be told. Only facts about the player's own choice, never the marks still missing. */
sealed interface Verdict {
    /** Nothing was chosen. Not an attempt. */
    data object Empty : Verdict
    data object Correct : Verdict
    /** All chosen marks are right, but there are more. */
    data class Partial(val found: Int, val total: Int) : Verdict
    /** [mark] is a valid move, but [technique] proves it and not the one asked for. */
    data class OtherMove(val mark: Mark, val technique: String) : Verdict
    /** The cell of [mark] is part of the pattern, which needs its candidate. */
    data class PatternCell(val mark: Mark) : Verdict
    /** The cell of [mark] does not see every cell it would have to see. */
    data class NotSeen(val mark: Mark) : Verdict
    /** The pattern does not prove [mark]. That does not mean it is wrong. */
    data class Unproven(val mark: Mark) : Verdict
}

/** The techniques, simplest first, that prove [mark] on this board as a placement or a removal. */
fun techniquesFor(mark: Mark, places: Boolean, at: Position): List<String> = TechniqueCatalog.entries.map { it.id }
    .filter { it in PatternFinder.supported }
    .filter { id -> PatternFinder.find(id, at).any { mark in if (places) it.placements else it.eliminations } }

/** Compare [answer] with the accepted answers of [exercise]. Several patterns may be right: the nearest one counts. */
fun judge(exercise: Exercise, answer: Set<Mark>): Verdict {
    if (answer.isEmpty()) return Verdict.Empty
    val target = exercise.answers.maxBy { accepted -> accepted.count { it in answer } }
    val wrong = answer.firstOrNull { it !in target }
        ?: return if (answer.size == target.size) Verdict.Correct else Verdict.Partial(answer.size, target.size)
    techniquesFor(wrong, exercise.places, exercise.position()).firstOrNull { it != exercise.technique }?.let { return Verdict.OtherMove(wrong, it) }
    if (exercise.places) return Verdict.Unproven(wrong)
    val pattern = exercise.pattern()
    val sameDigit = target.any { it.digit == wrong.digit }
    return when {
        wrong.cell in pattern.cells && wrong.digit in pattern.digits -> Verdict.PatternCell(wrong)
        (exercise.technique in setOf("xy-wing", "xyz-wing") || exercise.technique in Pattern.LINKED) && sameDigit && target.none { it.cell == wrong.cell } -> Verdict.NotSeen(wrong)
        else -> Verdict.Unproven(wrong)
    }
}

/**
 * One go at an exercise. It has its own answer and undo history, and knows nothing of games.
 *
 * @property fresh whether the exercise has not been tried or explained today, so that solving it now shows something
 * @property choices techniques to choose from before the move is asked for. Empty if the technique is named at once
 */
class PracticeSession(val exercise: Exercise, val fresh: Boolean, val choices: List<String> = emptyList()) {
    private val position = exercise.position()
    private val history = mutableListOf<Set<Mark>>()

    var answer: Set<Mark> = emptySet()
        private set
    var verdict: Verdict? = null
        private set
    var submissions = 0
        private set
    /** The pattern has been explained. */
    var explained = false
        private set
    /** The answer has been shown. */
    var revealed = false
        private set

    val solved: Boolean get() = verdict == Verdict.Correct
    /** Solved at the first submission of a fresh exercise, without help. Later explanations do not change that. */
    val alone: Boolean get() = result == AttemptResult.ALONE

    /** The technique is known, so the move can be asked for. */
    var identified = choices.isEmpty()
        private set
    /** The technique selected but not yet submitted. */
    var choice: String? = null
        private set
    /** Techniques that were submitted and are not the one. */
    val ruledOut: Set<String> get() = wrongChoices
    private val wrongChoices = mutableSetOf<String>()
    /** The name of the technique was shown rather than found. */
    var told = false
        private set

    private val helped: Boolean get() = explained || revealed || told || wrongChoices.isNotEmpty() || submissions > 1
    /** What solving it showed. Null until it is solved, and fixed from then on. */
    var result: AttemptResult? = null
        private set

    fun choose(technique: String) {
        if (!identified && technique in choices && technique !in wrongChoices) choice = technique
    }

    /** Submit the selected technique. Null if there is none: that is not an attempt. */
    fun identify(): Boolean? {
        val chosen = choice?.takeIf { !identified } ?: return null
        choice = null
        if (chosen == exercise.technique) identified = true else wrongChoices += chosen
        return identified
    }

    fun tell() {
        if (identified) return
        told = true
        identified = true
        choice = null
    }

    val canUndo: Boolean get() = !solved && history.isNotEmpty()

    /** Choose or release a candidate. A placement question has one answer, so another choice replaces it. */
    fun toggle(mark: Mark): Boolean {
        if (solved || !identified || !position.has(mark.cell, mark.digit)) return false
        change(if (mark in answer) answer - mark else if (exercise.places) setOf(mark) else answer + mark)
        return true
    }

    /** Release what is chosen in [cell], or everything. */
    fun clear(cell: Int? = null) {
        val left = if (cell == null) emptySet() else answer.filter { it.cell != cell }.toSet()
        if (!solved && left != answer) change(left)
    }

    private fun change(next: Set<Mark>) {
        history += answer
        answer = next
        verdict = null
    }

    fun undo() {
        if (!canUndo) return
        answer = history.removeAt(history.lastIndex)
        verdict = null
    }

    fun submit(stillFresh: Boolean = true): Verdict {
        verdict?.takeIf { it == Verdict.Correct }?.let { return it }
        if (!identified) return Verdict.Empty
        val result = judge(exercise, answer)
        if (result != Verdict.Empty) submissions++
        verdict = result
        if (result == Verdict.Correct) this.result = when {
            helped -> AttemptResult.HELPED
            fresh && stillFresh -> AttemptResult.ALONE
            else -> AttemptResult.REPEATED
        }
        return result
    }

    fun explain() {
        tell()
        explained = true
    }

    fun reveal() {
        tell()
        explained = true
        revealed = true
    }
}

/** What is known about an exercise, for choosing the next one. [triedOn] is when it was last tried, null for never. */
data class ExerciseHistory(val alone: Boolean = false, val triedOn: Int? = null)

/**
 * The exercise to do after [current]: one of [pool] that was never solved alone and is waiting longest, and in a mixed
 * review one of another technique if there is a choice. The current one only returns if it is all there is.
 */
fun nextExercise(pool: List<Exercise>, current: Exercise?, history: (Exercise) -> ExerciseHistory, mixed: Boolean = false, random: (Int) -> Int = { 0 }): Exercise? {
    val others = pool.filter { it.id != current?.id }.ifEmpty { pool }
    val changed = if (mixed) others.filter { it.technique != current?.technique }.ifEmpty { others } else others
    val known = changed.associateWith(history)
    fun rank(exercise: Exercise) = known.getValue(exercise).let { (if (it.alone) 1 else 0) to (it.triedOn ?: Int.MIN_VALUE) }
    val best = changed.minWithOrNull(compareBy<Exercise> { rank(it).first }.thenBy { rank(it).second }) ?: return null
    return changed.filter { rank(it) == rank(best) }.let { it[random(it.size)] }
}
