package domain.review

import domain.DifficultyCategory
import domain.SavedGameState
import domain.learn.House
import domain.learn.Position
import kotlinx.serialization.Serializable

/** What led to an entry of the timeline. The letter is stored, so it never changes its meaning. */
enum class EventKind(val letter: Char) {
    /** The player entered, erased or marked something. */
    MOVE('M'),
    /** The player took the last action back. */
    UNDO('U'),
    /** The player pressed Apply in a hint. */
    HINT_APPLIED('A'),
    /** The app replaced the notes, because the way of keeping them was changed. */
    NOTES_RESET('R'),
    /** The player asked for hints. That says nothing about whether any came. */
    HINT_REQUESTED('Q'),
    /** Hints arrived and were put on the screen. */
    HINT_SHOWN('S');

    val changesBoard: Boolean get() = this != HINT_REQUESTED && this != HINT_SHOWN
}

/** One cell before and after an event, as codes of [Board]. Holding both makes an event work in either direction. */
data class CellChange(val cell: Int, val before: Int, val after: Int)

data class TimelineEvent(val kind: EventKind, val changes: List<CellChange> = emptyList())

/**
 * The digits and notes on a board. Each cell has a code: the digit plus 512, or for an open cell the digits that the
 * player has crossed out as a bit mask, with 1 for digit 1, 2 for digit 2, 4 for digit 3.
 */
class Board(private val codes: IntArray) {
    init { require(codes.size == 81) }

    fun code(cell: Int): Int = codes[cell]
    fun value(cell: Int): Int = valueOf(codes[cell])
    fun crossedOut(cell: Int): Set<Int> = maskDigits(codes[cell])
    val values: String get() = (0..80).joinToString("") { "${value(it)}" }
    val complete: Boolean get() = (0..80).all { value(it) != 0 }

    /** Whether no house holds a digit twice. */
    val legal: Boolean get() = House.all.all { house -> house.cells.map(::value).filter { it != 0 }.let { it.size == it.toSet().size } }

    /** The candidates as the player saw them: what the rules allow, without what was crossed out. */
    fun notes(): Position = Position.of(values).let { rules -> Position(rules.values, (0..80).map { rules.candidates[it] - crossedOut(it) }) }

    fun with(changes: List<CellChange>, forward: Boolean): Board = Board(codes.copyOf().also { next ->
        for (change in changes) next[change.cell] = if (forward) change.after else change.before
    })

    override fun equals(other: Any?) = other is Board && codes.contentEquals(other.codes)
    override fun hashCode() = codes.contentHashCode()

    companion object {
        const val FILLED = 512
        const val ALL_OUT = 511

        fun isCode(code: Int) = code in 0..ALL_OUT || code in FILLED + 1..FILLED + 9
        fun valueOf(code: Int): Int = if (code > FILLED) code - FILLED else 0
        fun maskDigits(code: Int): Set<Int> = if (code >= FILLED) emptySet() else (1..9).filter { code and (1 shl (it - 1)) != 0 }.toSet()

        /** From the state string of a saved game. Null if it is not one. */
        fun ofState(state: String): Board? {
            if (state.length != 810 || state.any { it !in '0'..'9' }) return null
            return Board(IntArray(81) { cell ->
                val value = state[cell].digitToInt()
                if (value != 0) FILLED + value
                else (0..8).sumOf { if (state[81 + cell * 9 + it] == '1') 1 shl it else 0 }
            })
        }

        fun changes(from: Board, to: Board): List<CellChange> =
            (0..80).filter { from.code(it) != to.code(it) }.map { CellChange(it, from.code(it), to.code(it)) }
    }
}

/** Short text for boards and events: pairs of letters for numbers up to 1023, and a capital letter for each event. */
internal object TimelineText {
    private const val DIGITS = "0123456789abcdefghijklmnopqrstuv"
    private const val CHANGE = 6  // Cell, before and after

    private fun pair(number: Int) = "${DIGITS[number shr 5]}${DIGITS[number and 31]}"
    private fun number(text: String, at: Int): Int? {
        val (high, low) = DIGITS.indexOf(text[at]) to DIGITS.indexOf(text[at + 1])
        return if (high < 0 || low < 0) null else high * 32 + low
    }

    fun write(board: Board): String = (0..80).joinToString("") { pair(board.code(it)) }

    fun board(text: String): Board? {
        if (text.length != 162) return null
        val codes = (0..80).map { number(text, it * 2)?.takeIf(Board::isCode) ?: return null }
        return Board(codes.toIntArray())
    }

    fun write(event: TimelineEvent): String =
        event.kind.letter + event.changes.joinToString("") { pair(it.cell) + pair(it.before) + pair(it.after) }

    /** Null as soon as anything is not as this version writes it: half an event is worse than none. */
    fun events(text: String): List<TimelineEvent>? {
        val events = mutableListOf<TimelineEvent>()
        var at = 0
        while (at < text.length) {
            val kind = EventKind.entries.find { it.letter == text[at] } ?: return null
            var end = at + 1
            while (end < text.length && text[end] !in 'A'..'Z') end++
            if ((end - at - 1) % CHANGE != 0) return null
            val changes = (at + 1 until end step CHANGE).map { start ->
                val cell = number(text, start)?.takeIf { it in 0..80 } ?: return null
                val before = number(text, start + 2)?.takeIf(Board::isCode) ?: return null
                val after = number(text, start + 4)?.takeIf(Board::isCode) ?: return null
                CellChange(cell, before, after)
            }
            if (kind.changesBoard == changes.isEmpty() || changes.any { it.before == it.after }) return null
            if (changes.map { it.cell }.toSet().size != changes.size) return null
            events += TimelineEvent(kind, changes)
            at = end
        }
        return events
    }
}

/**
 * How one attempt at a puzzle was played: a board and what changed on it, in order. It has no times of day and no
 * durations, so nothing can be said about how long a move took.
 *
 * @property id the save and the attempt, as in GameResult
 * @property partial the attempt had already begun when recording started, so [start] is not the untouched puzzle
 * @property cut recording stopped at the size limit, so the end of the attempt is missing
 * @property finish the digits of the solved board. Empty while the game goes on
 * @property savedAt orders the timelines by age. Not shown
 */
@Serializable
data class Timeline(
    val version: Int,
    val id: String,
    val givens: String,
    val start: String,
    val events: String = "",
    val partial: Boolean = false,
    val cut: Boolean = false,
    val finish: String = "",
    val savedAt: Long = 0,
    // What the review says about the puzzle, also when its save has been deleted
    val category: DifficultyCategory = DifficultyCategory.CUSTOM,
    val boardId: String = "",
    val title: String = "",
    val completedOn: String? = null
) {
    fun belongsTo(game: SavedGameState, attemptId: String): Boolean =
        id == attemptId && boardId == game.boardId.ifEmpty { game.puzzleId } && givens == game.reviewGivens()

    companion object {
        const val VERSION = 1
        /** The most characters of events in one timeline: over 3,000 changes. A solve by hand has a few hundred. */
        const val MAX_EVENTS = 24_000
        const val MAX_TITLE = 60
    }
}

private fun SavedGameState.reviewGivens() = puzzleString.map { if (it in '1'..'9') it else '0' }.joinToString("")

/** The board the first event starts from, together with what is known about it. */
fun timelineFor(game: SavedGameState, id: String): Timeline? {
    val givens = game.reviewGivens()
    val board = Board.ofState(game.currentState) ?: return null
    if (givens.length != 81) return null
    val untouched = board.values == givens && game.actionStack.isEmpty() && game.hintCount == 0 && game.importedProgress != true &&
        (0..80).filter { board.value(it) == 0 }.map(board::code).toSet().let { it.size <= 1 && it.all { code -> code == 0 || code == Board.ALL_OUT } }
    return Timeline(Timeline.VERSION, id, givens, TimelineText.write(board), partial = !untouched, category = game.category,
        boardId = game.boardId.ifEmpty { game.puzzleId }, title = game.title.trim().take(Timeline.MAX_TITLE))
}

/** A timeline while the game goes on: the text that is stored, and the board it has led to. */
class Recording private constructor(val timeline: Timeline, val board: Board, private val previous: Board?, private val lastEvent: Int) {
    /**
     * Add what led from [before] to [after]. If [before] is the board of one event ago, the last event was stored but
     * its move was not, because the page was closed in between: the event is dropped. Null if [before] is neither, so
     * that something happened which was not recorded.
     */
    fun plus(kind: EventKind, before: Board, after: Board): Recording? {
        if (timeline.cut) return this
        val base = when (before) {
            board -> this
            previous -> Recording(timeline.copy(events = timeline.events.take(lastEvent)), before, null, lastEvent)
            else -> return null
        }
        val changes = Board.changes(before, after)
        if (changes.isEmpty() == kind.changesBoard) return base
        val text = base.timeline.events + TimelineText.write(TimelineEvent(kind, changes))
        if (text.length > Timeline.MAX_EVENTS) return Recording(base.timeline.copy(cut = true), base.board, null, base.timeline.events.length)
        // A mark leaves the board as it is, so it cannot be told from a move that was lost
        return Recording(base.timeline.copy(events = text), after, before.takeIf { it != after }, base.timeline.events.length)
    }

    companion object {
        fun of(timeline: Timeline): Recording? {
            val replay = Replay.of(timeline, finished = false) ?: return null
            return Recording(timeline, replay.end, null, timeline.events.length).let { full ->
                // The last event starts at the last capital letter
                val last = timeline.events.indexOfLast { it in 'A'..'Z' }
                val event = replay.events.lastOrNull()?.takeIf { it.kind.changesBoard } ?: return full
                Recording(timeline, full.board, full.board.with(event.changes, forward = false), last)
            }
        }
    }
}

/** One move as the player would count it. Notes made one after the other in the same cell are one step. */
class Step(val kind: EventKind, val changes: List<CellChange>) {
    /** Digits that were entered, as cell to digit. */
    val placed: List<Pair<Int, Int>> get() = changes.filter { it.after > Board.FILLED }.map { it.cell to Board.valueOf(it.after) }
    /** Digits that were taken off the board. */
    val removed: List<Pair<Int, Int>> get() = changes.filter { it.before > Board.FILLED }.map { it.cell to Board.valueOf(it.before) }
    val onlyNotes: Boolean get() = changes.all { it.before < Board.FILLED && it.after < Board.FILLED }
    val cells: Set<Int> get() = changes.map { it.cell }.toSet()
}

/**
 * A timeline that has been checked and can be walked through in both directions. Position 0 is the first board, and
 * position n the board after n steps.
 *
 * @property hints what was asked for and shown at each position
 */
class Replay private constructor(
    val timeline: Timeline, val start: Board, val end: Board, internal val events: List<TimelineEvent>,
    val steps: List<Step>, val hints: List<Pair<Int, EventKind>>
) {
    private var at = 0
    private var board = start

    /** The board at [position]. Walks from the last one asked for, forward or backward. */
    fun board(position: Int): Board {
        val target = position.coerceIn(0, steps.size)
        while (at < target) board = board.with(steps[at++].changes, forward = true)
        while (at > target) board = board.with(steps[--at].changes, forward = false)
        return board
    }

    companion object {
        /**
         * Null for a timeline that contradicts itself: another version, an event that does not start from the board
         * before it, a given that changes. A [finished] one must also lead to its solved board, unless it was cut.
         */
        fun of(timeline: Timeline, finished: Boolean): Replay? {
            if (timeline.version != Timeline.VERSION || timeline.givens.length != 81 || timeline.givens.any { it !in '0'..'9' }) return null
            if (timeline.events.length > Timeline.MAX_EVENTS) return null
            val start = TimelineText.board(timeline.start) ?: return null
            if ((0..80).any { timeline.givens[it] != '0' && start.value(it) != timeline.givens[it].digitToInt() }) return null
            val events = TimelineText.events(timeline.events) ?: return null
            var board = start
            for (event in events) {
                if (event.changes.any { board.code(it.cell) != it.before || timeline.givens[it.cell] != '0' }) return null
                board = board.with(event.changes, forward = true)
            }
            if (finished) {
                if (timeline.finish.length != 81 || timeline.finish.any { it !in '1'..'9' }) return null
                if ((0..80).any { timeline.givens[it] != '0' && timeline.givens[it] != timeline.finish[it] }) return null
                if (House.all.any { house -> house.cells.map { timeline.finish[it] }.toSet().size != 9 }) return null
                if (!timeline.cut && board.values != timeline.finish) return null
            }
            val (steps, hints) = grouped(events)
            return Replay(timeline, start, board, events, steps, hints)
        }

        private fun grouped(events: List<TimelineEvent>): Pair<List<Step>, List<Pair<Int, EventKind>>> {
            val steps = mutableListOf<Step>()
            val hints = mutableListOf<Pair<Int, EventKind>>()
            var open = false  // Whether another note in the same cell still belongs to the last step
            for (event in events) {
                if (!event.kind.changesBoard) {
                    hints += steps.size to event.kind
                    open = false
                    continue
                }
                val step = Step(event.kind, event.changes)
                val note = event.kind == EventKind.MOVE && step.onlyNotes && event.changes.size == 1
                val last = steps.lastOrNull()
                if (open && note && last != null && last.cells == step.cells) {
                    steps.removeAt(steps.lastIndex)
                    val joined = CellChange(step.changes[0].cell, last.changes[0].before, step.changes[0].after)
                    // A note that was made and taken back at once leaves nothing to look at
                    if (joined.before != joined.after) steps += Step(EventKind.MOVE, listOf(joined)) else open = false
                } else {
                    steps += step
                    open = note
                }
            }
            return steps to hints
        }
    }
}
