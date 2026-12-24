package domain.review

import domain.SolutionFinder
import domain.learn.*

/** Why a position is worth another look. Each can be read off the timeline. */
enum class MomentReason {
    /** Hints were asked for here. */
    HINT,
    /** The next entry was changed later. */
    CORRECTION,
    /** The next move was a different one. */
    AVAILABLE
}

/**
 * A position of the player's own game with one step that can be proven there.
 *
 * @property position the board before the next move
 * @property at the digits of that board, with every candidate that the rules allow. Notes play no part
 * @property evidence cells that show why it is right, see [evidenceFor]
 * @property house what the question names, if the pattern belongs to a house
 * @property next what the player did next, or null at the end of a recording
 * @property corrected the cell whose entry was changed later
 */
class Moment(
    val position: Int, val reason: MomentReason, val pattern: Pattern, val at: Position, val evidence: Set<Int>,
    val house: House?, val next: Step?, val corrected: Int?
) {
    val technique: String get() = pattern.technique
    /** Whether the next move did just this. */
    val taken: Boolean get() = next != null && pattern.isTakenBy(next)
}

private fun Pattern.isTakenBy(step: Step): Boolean =
    if (placements.isNotEmpty()) placements.all { (it.cell to it.digit) in step.placed }
    else step.kind != EventKind.UNDO && step.onlyNotes && eliminations.all { mark ->
        step.changes.any { it.cell == mark.cell && mark.digit in Board.maskDigits(it.after) && mark.digit !in Board.maskDigits(it.before) }
    }

/**
 * Looks for moments in a finished game, a position at a time, so that a caller can pause in between. The same game
 * always gives the same moments.
 *
 * The solution is used twice, and never as a reason: to leave out positions that hold a wrong digit, from which
 * anything would follow, and to refuse a step that contradicts it. A puzzle with several solutions gets no moments.
 */
class Coach(private val replay: Replay) {
    companion object {
        const val MOST = 3
        private const val MAX_POSITIONS = 120
        /** Enough for any ordinary puzzle, few enough not to be noticed. */
        private const val MAX_NODES = 200_000
        /** With fewer open cells, a single is easy to come by. */
        private const val LATE = 20

        /** What a moment can be about, simplest first. All of them have a lesson. A lone place is easier to see than a lone candidate. */
        val techniques: List<String> = listOf("hidden-single", "naked-single") +
            TechniqueCatalog.courses.map { it.id }.filter { it !in setOf("hidden-single", "naked-single") }
        private val singles = setOf("hidden-single", "naked-single")
    }

    /** A position to look at, or the check of the puzzle, which comes first. */
    private class Task(val position: Int, val reason: MomentReason, val corrected: Int? = null, val wrong: Int? = null)
    private class Found(val moment: Moment, val open: Int, val choices: Int) {
        val single get() = moment.technique in singles
    }

    private val finish = replay.timeline.finish
    private val tasks = ArrayDeque<Task>()
    private val found = mutableListOf<Found>()
    private val positions = mutableMapOf<String, Position>()
    private var checked = false

    /** The best moments, at most [MOST], the most useful one first. Complete once [work] returns false. */
    var moments: List<Moment> = emptyList()
        private set
    /** False if the puzzle cannot be shown to have one solution, so that nothing is suggested. */
    var usable = true
        private set

    /** Look at one more position. False when there is nothing left to do. */
    fun work(): Boolean {
        if (!checked) {
            checked = true
            usable = SolutionFinder.uniqueSolution(replay.timeline.givens, MAX_NODES) == finish
            if (usable) plan()
            return tasks.isNotEmpty()
        }
        val task = tasks.removeFirstOrNull() ?: return false
        look(task)
        if (tasks.isEmpty()) moments = choose()
        return tasks.isNotEmpty()
    }

    private fun plan() {
        replay.hints.map { it.first }.distinct().mapTo(tasks) { Task(it, MomentReason.HINT) }
        replay.steps.forEachIndexed { index, step ->
            step.placed.firstOrNull { (cell, digit) -> step.kind != EventKind.UNDO && finish[cell].digitToInt() != digit }
                ?.let { (cell, digit) -> tasks += Task(index, MomentReason.CORRECTION, cell, digit) }
        }
        replay.steps.indices.filter { replay.steps[it].kind == EventKind.MOVE && replay.steps[it].placed.isNotEmpty() }
            .distinctBy { replay.board(it).values }.mapTo(tasks) { Task(it, MomentReason.AVAILABLE) }
        while (tasks.size > MAX_POSITIONS) tasks.removeLast()
    }

    private fun look(task: Task) {
        val board = replay.board(task.position)
        if (board.complete || (0..80).any { board.value(it) != 0 && board.value(it) != finish[it].digitToInt() }) return
        val at = positions.getOrPut(board.values) { Position.of(board.values) }
        val next = replay.steps.getOrNull(task.position)
        val open = (0..80).count { board.value(it) == 0 }

        fun moment(pattern: Pattern): Moment? = evidenceFor(pattern, at)?.let {
            Moment(task.position, task.reason, pattern, at, it, houseOf(pattern, at), next, task.corrected)
        }
        fun sound(technique: String): List<Pattern> = PatternFinder.find(technique, at).filter { pattern ->
            pattern.placements.all { finish[it.cell].digitToInt() == it.digit } && pattern.eliminations.none { finish[it.cell].digitToInt() == it.digit } &&
                (pattern.placements.isNotEmpty() || pattern.eliminations.any { !crossedOut(board, it) })
        }
        /** The clearest pattern of the first technique that has one. */
        fun simplest(among: List<String> = techniques, wanted: (Pattern) -> Boolean): Pair<Moment, Int>? = among.firstNotNullOfOrNull { technique ->
            val patterns = sound(technique).filter(wanted)
            patterns.sortedWith(clearest(next, patterns, at)).firstNotNullOfOrNull(::moment)?.let { it to patterns.flatMap { p -> p.effects }.toSet().size }
        }

        val result = when (task.reason) {
            MomentReason.HINT -> simplest { true }
            // First the place of the corrected entry, then what rules that entry out, then any sure step
            MomentReason.CORRECTION -> simplest(singles.toList()) { pattern -> pattern.placements.any { it.cell == task.corrected } }
                ?: simplest { pattern -> Mark(task.corrected!!, task.wrong!!) in pattern.eliminations }
                ?: simplest { true }
            MomentReason.AVAILABLE -> simplest { next == null || !it.isTakenBy(next) }
        } ?: return
        found += Found(result.first, open, result.second)
    }

    /** Whether the player had already ruled [mark] out. A cell without any notes says nothing. */
    private fun crossedOut(board: Board, mark: Mark): Boolean =
        board.code(mark.cell) != Board.ALL_OUT && mark.digit in board.crossedOut(mark.cell)

    /** The house to name in the question. For a naked single, one that has no other. */
    private fun houseOf(pattern: Pattern, at: Position): House? = when {
        pattern.technique == "naked-single" -> House.of(pattern.cells.single()).asReversed().let { houses ->
            houses.find { house -> at.open(house).count { at.candidates[it].size == 1 } == 1 } ?: houses.first()
        }
        pattern.houses.size == 1 -> pattern.houses.single()
        else -> null
    }

    /** Patterns near the player's next move first, then those that the question describes without doubt. Never leaves a tie. */
    private fun clearest(next: Step?, all: List<Pattern>, at: Position): Comparator<Pattern> {
        fun rivals(pattern: Pattern) = houseOf(pattern, at)?.let { house -> all.count { other ->
            if (pattern.technique == "naked-single") other.cells.single() in house.cells else other.houses == pattern.houses } }
            ?: all.count { it.digits.last() == pattern.digits.last() }
        val order = listOf(HouseType.BOX, HouseType.ROW, HouseType.COLUMN)
        return compareBy<Pattern> { pattern -> if (next != null && pattern.effects.any { it.cell in next.cells }) 0 else 1 }
            .thenBy { if (rivals(it) == 1) 0 else 1 }
            .thenBy { pattern -> pattern.houses.firstOrNull()?.let { order.indexOf(it.type) } ?: 0 }
            .thenBy { pattern -> pattern.houses.joinToString { "${it.index}" } }
            .thenBy { pattern -> pattern.cells.joinToString { "${it + 10}" } }
            .thenBy { pattern -> pattern.digits.joinToString() }
    }

    /** One of each reason before a second of any, and techniques that were not shown yet before others. */
    private fun choose(): List<Moment> {
        val order = compareBy<Found> { if (it.single) 1 else 0 }
        val groups = MomentReason.entries.map { reason ->
            found.filter { it.moment.reason == reason }.sortedWith(
                if (reason != MomentReason.AVAILABLE) order.thenBy { it.moment.position }
                // Where little else was possible, the step mattered most
                else order.thenBy { if (it.single) 0 else techniques.indexOf(it.moment.technique) }
                    .thenBy { if (it.open < LATE) 1 else 0 }.thenBy { it.choices }.thenBy { it.moment.position }
            ).toMutableList()
        }
        val chosen = mutableListOf<Moment>()
        while (chosen.size < MOST && groups.any { it.isNotEmpty() }) for (group in groups) {
            if (chosen.size == MOST) break
            // The same step, or the same position, is one moment
            group.removeAll { candidate -> chosen.any { it.pattern.effects == candidate.moment.pattern.effects || it.position == candidate.moment.position } }
            val pick = group.firstOrNull { candidate -> chosen.none { it.technique == candidate.moment.technique } } ?: group.firstOrNull() ?: continue
            group.remove(pick)
            chosen += pick.moment
        }
        return chosen
    }
}
