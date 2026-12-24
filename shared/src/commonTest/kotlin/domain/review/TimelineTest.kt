package domain.review

import domain.DifficultyCategory
import domain.SavedGameState
import kotlin.test.*

internal const val GIVENS = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"
internal const val SOLUTION = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"

/** Plays on a board the way the app does: each move is a new state of the saved game. */
internal class Player(givens: String = GIVENS, start: String = givens, marks: Boolean = false) {
    private var values = start.map { it.digitToInt() }
    private var out = List(81) { if (marks && start[it] == '0') (1..9).toSet() else emptySet() }
    private val before = ArrayDeque<Pair<List<Int>, List<Set<Int>>>>()
    val state get() = values.joinToString("") + out.joinToString("") { cell -> (1..9).joinToString("") { if (it in cell) "1" else "0" } }
    val board get() = Board.ofState(state)!!
    val boards = mutableListOf<Board>()
    var recording = Recording.of(timelineFor(game(givens, state), "p#0")!!)!!
        private set

    fun record(kind: EventKind, change: () -> Unit) = apply {
        val old = board
        change()
        recording = recording.plus(kind, old, board)!!
        if (kind.changesBoard) boards += board
    }
    private fun remember() { before.addLast(values to out) }
    fun enter(cell: Int, digit: Int, kind: EventKind = EventKind.MOVE) = record(kind) { remember(); values = values.toMutableList().also { it[cell] = digit } }
    fun note(cell: Int, digit: Int) = record(EventKind.MOVE) {
        remember(); out = out.toMutableList().also { it[cell] = if (digit in it[cell]) it[cell] - digit else it[cell] + digit }
    }
    fun notes(vararg marks: Pair<Int, Int>, kind: EventKind = EventKind.MOVE) = record(kind) {
        remember(); out = out.mapIndexed { cell, old -> old + marks.filter { it.first == cell }.map { it.second } }
    }
    fun undo() = record(EventKind.UNDO) { before.removeLast().let { values = it.first; out = it.second } }
    fun mark(kind: EventKind) = record(kind) {}
    /** Fill in the rest in order. */
    fun solve(solution: String = SOLUTION, order: List<Int> = (0..80).toList()) = apply { for (cell in order) if (values[cell] != solution[cell].digitToInt()) enter(cell, solution[cell].digitToInt()) }
    fun finished(solution: String = SOLUTION) = recording.timeline.copy(finish = solution)

    companion object {
        fun game(givens: String, state: String, stack: List<String> = emptyList()) = SavedGameState("p", givens, state, null, DifficultyCategory.HARD, 1f, 0, 0, 0, false, 0, stack)
    }
}

class TimelineTest {
    private val first = SOLUTION.indices.first { GIVENS[it] == '0' }

    @Test fun aReplayPassesThroughEveryBoardInBothDirections() {
        val player = Player().enter(2, 1).notes(3 to 1, 3 to 2, 5 to 7).enter(2, 0).enter(2, 4).undo().undo().solve()
        val replay = Replay.of(player.finished(), finished = true)!!
        assertEquals(player.boards.size, replay.steps.size)
        val all = listOf(Player().board) + player.boards
        for (at in all.indices) assertEquals(all[at], replay.board(at), "forward to $at")
        for (at in all.indices.reversed()) assertEquals(all[at], replay.board(at), "back to $at")
        for (at in listOf(40, 3, 51, 0, all.lastIndex, 7)) assertEquals(all[at], replay.board(at), "jump to $at")
        assertEquals(SOLUTION, replay.end.values)
    }

    @Test fun undoAndANewMoveAfterItAreBothKept() {
        val replay = Replay.of(Player().enter(2, 1).undo().enter(2, 4).recording.timeline, finished = false)!!
        assertEquals(listOf(EventKind.MOVE, EventKind.UNDO, EventKind.MOVE), replay.steps.map { it.kind })
        assertEquals(listOf(2 to 1), replay.steps[1].removed)
        assertEquals(listOf(0, 1, 0, 4), (0..3).map { replay.board(it).value(2) })
    }

    @Test fun compoundEditsStayWholeAndNotesInOneCellAreOneStep() {
        val player = Player().note(2, 1).note(2, 2).note(2, 6).notes(3 to 1, 5 to 1, 6 to 1).note(3, 4)
        val steps = Replay.of(player.recording.timeline, finished = false)!!.steps
        assertEquals(listOf(setOf(2), setOf(3, 5, 6), setOf(3)), steps.map { it.cells })
        assertEquals(setOf(1, 2, 6), Board.maskDigits(steps[0].changes.single().after))
        assertTrue(steps.all { it.onlyNotes })
        // An undo is a step of its own, and so is a note that follows a request for hints
        assertEquals(2, Replay.of(Player().note(2, 1).undo().recording.timeline, false)!!.steps.size)
        val asked = Replay.of(Player().note(2, 1).mark(EventKind.HINT_REQUESTED).note(2, 2).recording.timeline, false)!!
        assertEquals(2, asked.steps.size)
        assertEquals(listOf(1 to EventKind.HINT_REQUESTED), asked.hints)
        // Made and taken back by hand
        assertEquals(0, Replay.of(Player().note(2, 1).note(2, 1).recording.timeline, false)!!.steps.size)
    }

    @Test fun marksAreNotesToo() {
        val player = Player(marks = true)
        assertFalse(player.recording.timeline.partial)
        val replay = Replay.of(player.note(2, 4).recording.timeline, false)!!
        assertEquals(emptySet(), replay.board(0).notes().candidates[2])
        assertEquals(setOf(4), replay.board(1).notes().candidates[2])
    }

    @Test fun hintsAreToldFromMoves() {
        val player = Player().enter(2, 4).mark(EventKind.HINT_REQUESTED).mark(EventKind.HINT_SHOWN).enter(3, 6, EventKind.HINT_APPLIED).mark(EventKind.HINT_REQUESTED).solve()
        val replay = Replay.of(player.finished(), true)!!
        assertEquals(listOf(1 to EventKind.HINT_REQUESTED, 1 to EventKind.HINT_SHOWN, 2 to EventKind.HINT_REQUESTED), replay.hints)
        assertEquals(listOf(1), replay.steps.indices.filter { replay.steps[it].kind == EventKind.HINT_APPLIED })
    }

    @Test fun aMoveThatWasNeverSavedIsDropped() {
        val player = Player().enter(2, 4)
        val saved = player.board
        val ahead = player.enter(3, 1).recording
        // Reload: the game is still at the older board, and goes on from there
        val reopened = Recording.of(ahead.timeline)!!
        val after = saved.with(listOf(CellChange(3, saved.code(3), Board.FILLED + 6)), true)
        val replay = Replay.of(reopened.plus(EventKind.MOVE, saved, after)!!.timeline, false)!!
        assertEquals(listOf(listOf(2 to 4), listOf(3 to 6)), replay.steps.map { it.placed })
        // Two moves ago, or a board from elsewhere, is not explained by that
        assertNull(reopened.plus(EventKind.MOVE, Player().board, after))
    }

    @Test fun aStartedGameIsMarkedAsPartial() {
        assertFalse(timelineFor(Player.game(GIVENS, Player().state), "p#0")!!.partial)
        assertTrue(timelineFor(Player.game(GIVENS, Player().enter(2, 4).state), "p#0")!!.partial)
        assertTrue(timelineFor(Player.game(GIVENS, Player().note(2, 4).state), "p#0")!!.partial)
        assertTrue(timelineFor(Player.game(GIVENS, Player().state, listOf("R1C3=4")), "p#0")!!.partial)
        assertTrue(timelineFor(Player.game(GIVENS, Player().state).copy(importedProgress = true), "p#0")!!.partial)
        assertNull(timelineFor(Player.game(GIVENS, "123"), "p#0"))
    }

    @Test fun recordingStopsAtTheLimitAndSaysSo() {
        val player = Player()
        while (!player.recording.timeline.cut) player.note(2, 1)
        val timeline = player.note(2, 2).solve().finished()
        assertTrue(timeline.events.length <= Timeline.MAX_EVENTS)
        assertNotNull(Replay.of(timeline, true))
        assertNull(Replay.of(timeline.copy(cut = false), true), "without the mark it does not reach its end")
    }

    @Test fun malformedTimelinesAreRefused() {
        val good = Player().enter(2, 1).undo().notes(3 to 1, 5 to 7).solve().finished()
        assertNotNull(Replay.of(good, true))
        fun refused(why: String, bad: Timeline) = assertNull(Replay.of(bad, true), why)
        refused("newer", good.copy(version = 2))
        refused("short givens", good.copy(givens = good.givens.drop(1)))
        refused("other givens", good.copy(givens = "9" + good.givens.drop(1)))
        refused("short start", good.copy(start = good.start.drop(1)))
        refused("impossible code", good.copy(start = "vv" + good.start.drop(2)))
        refused("half an event", good.copy(events = good.events.dropLast(1)))
        refused("missing end", good.copy(events = good.events.dropLast(7)))
        refused("missing beginning", good.copy(events = good.events.drop(7)))
        refused("unknown kind", good.copy(events = "X" + good.events.drop(1)))
        refused("no letter", good.copy(events = good.events.drop(1)))
        refused("other end", good.copy(finish = good.finish.reversed()))
        refused("no end", good.copy(finish = ""))
        refused("a mark with changes", good.copy(events = "Q" + good.events.drop(1)))
        refused("a move without changes", good.copy(events = "M" + good.events))
        refused("too long", good.copy(events = "Q".repeat(Timeline.MAX_EVENTS + 1)))
        // A given is never changed, and a change starts from what is there
        val given = TimelineText.write(TimelineEvent(EventKind.MOVE, listOf(CellChange(0, Board.FILLED + 5, 0))))
        refused("a given erased", good.copy(events = given + good.events))
        val elsewhere = TimelineText.write(TimelineEvent(EventKind.MOVE, listOf(CellChange(first, Board.FILLED + 5, 0))))
        refused("a digit that was not there", good.copy(events = elsewhere + good.events))
    }

    @Test fun everyCodeSurvivesBeingWritten() {
        val codes = (0..Board.ALL_OUT) + (Board.FILLED + 1..Board.FILLED + 9)
        for (part in codes.chunked(81)) {
            val board = Board(IntArray(81) { part.getOrElse(it) { 0 } })
            assertEquals(board, TimelineText.board(TimelineText.write(board)))
        }
        val event = TimelineEvent(EventKind.MOVE, listOf(CellChange(0, 0, 511), CellChange(80, 521, 0)))
        assertEquals(listOf(event), TimelineText.events(TimelineText.write(event)))
    }
}
