package domain.review

import domain.learn.*
import java.io.File
import kotlin.random.Random
import kotlin.system.measureNanoTime
import kotlin.test.*

/** The analysis on solves of real puzzles, in a fixed order of moves that is as good as random. */
class CoachSweepTest {
    private val puzzles = File("../web/src/jsMain/resources/puzzles").listFiles()!!.filter { it.extension == "json" }.sorted().flatMap { file ->
        Regex(""""givens":"([\d.]{81})","solution":"(\d{81})"""").findAll(file.readText()).map { it.groupValues[1].replace('.', '0') to it.groupValues[2] }
    }

    /** The proof is written apart from the search: both must agree, on every technique, and with the solution. */
    @Test fun everythingFoundOnRealBoardsIsProven() {
        val seen = mutableMapOf<String, Int>()
        val random = Random(19)
        for ((givens, solution) in puzzles) repeat(3) {
            val share = random.nextDouble(0.0, 0.5)
            val at = Position.of((0..80).joinToString("") { if (givens[it] != '0' || random.nextDouble() < share) "${solution[it]}" else "0" })
            for (technique in Coach.techniques) for (pattern in PatternFinder.find(technique, at)) {
                assertNotNull(evidenceFor(pattern, at), "$pattern on ${at.values}")
                assertTrue(pattern.placements.all { solution[it.cell].digitToInt() == it.digit } && pattern.eliminations.none { solution[it.cell].digitToInt() == it.digit }, "$pattern on ${at.values}")
                seen[technique] = (seen[technique] ?: 0) + 1
            }
        }
        assertEquals(Coach.techniques.toSet(), seen.keys, "each technique came up")
    }

    @Test fun everyPuzzleCanBeReviewed() {
        val random = Random(7)
        val techniques = mutableMapOf<String, Int>()
        val times = mutableListOf<Double>()
        for ((givens, solution) in puzzles) {
            val order = (0..80).shuffled(random)
            val player = Player(givens).mark(EventKind.HINT_REQUESTED).solve(solution, order)
            val replay = assertNotNull(Replay.of(player.finished(solution), true), givens)
            val coach = Coach(replay)
            times += measureNanoTime { while (coach.work()) Unit } / 1e6
            assertTrue(coach.usable, givens)
            for (moment in coach.moments) {
                techniques[moment.technique] = (techniques[moment.technique] ?: 0) + 1
                assertEquals(moment.evidence, evidenceFor(moment.pattern, moment.at))
                assertTrue(moment.reason != MomentReason.AVAILABLE || !moment.taken)
            }
        }
        times.sort()
        println("Reviewed ${puzzles.size} solves: median ${times[times.size / 2]} ms, 95% ${times[times.size * 95 / 100]} ms, most ${times.last()} ms. $techniques")
    }
}
