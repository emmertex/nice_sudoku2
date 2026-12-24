package domain.review

import domain.learn.*
import kotlin.test.*

class CoachTest {
    private fun coach(player: Player) = Coach(Replay.of(player.finished(), true)!!).also { while (it.work()) Unit }
    private fun describe(moment: Moment) = with(moment) { "$position $reason ${pattern.technique} ${pattern.houses} ${pattern.effects} $evidence" }

    @Test fun theSameGameGivesTheSameMoments() {
        val play = { Player().enter(2, 1).undo().mark(EventKind.HINT_REQUESTED).solve() }
        val (one, two) = coach(play()).moments to coach(play()).moments
        assertTrue(one.isNotEmpty() && one.size <= Coach.MOST)
        assertEquals(one.map(::describe), two.map(::describe))
    }

    @Test fun everyMomentIsProvenAndLeadsTowardsTheSolution() {
        val moments = coach(Player().enter(2, 1).undo().mark(EventKind.HINT_REQUESTED).solve()).moments
        for (moment in moments) {
            assertEquals(moment.evidence, evidenceFor(moment.pattern, moment.at))
            assertTrue(moment.pattern.placements.all { SOLUTION[it.cell].digitToInt() == it.digit } && moment.pattern.eliminations.none { SOLUTION[it.cell].digitToInt() == it.digit })
        }
        assertEquals(moments.size, moments.map { it.pattern.effects }.toSet().size)
        assertEquals(moments.size, moments.map { it.position }.toSet().size)
    }

    @Test fun aRequestForHintsComesFirst() {
        val moment = coach(Player().enter(2, 4).enter(3, 6).mark(EventKind.HINT_REQUESTED).solve()).moments.first()
        assertEquals(MomentReason.HINT, moment.reason)
        assertEquals(2, moment.position)
        // It goes on where the player did, if that is as clear
        assertEquals(5, moment.next!!.placed.single().first)
    }

    @Test fun aChangedEntryIsShownBeforeItWasMade() {
        val moment = coach(Player().enter(2, 4).enter(3, 2).enter(3, 0).solve()).moments.single { it.reason == MomentReason.CORRECTION }
        assertEquals(1, moment.position)
        assertEquals(3, moment.corrected)
        assertEquals(listOf(3 to 2), moment.next!!.placed)
        assertFalse(moment.taken)
    }

    @Test fun positionsWithAWrongDigitAreLeftOut() {
        // From the second move on, the wrong digit stays until the end
        val order = (0..80).filter { it != 3 } + 3
        val player = Player().enter(3, 2).mark(EventKind.HINT_REQUESTED).solve(order = order)
        val moments = coach(player).moments
        assertEquals(listOf(0), moments.map { it.position })
    }

    @Test fun anOpportunityIsNeverWhatWasDoneNext() {
        val moments = coach(Player().solve()).moments
        assertTrue(moments.isNotEmpty() && moments.all { it.reason == MomentReason.AVAILABLE && !it.taken })
    }

    @Test fun notesProveNothingAndAnEmptyCellIsNotAnOpinion() {
        // Wrong notes in every cell change nothing: they are the player's, not the board's
        val plain = coach(Player().solve())
        val noted = Player().notes(*(0..80).filter { GIVENS[it] == '0' }.map { it to SOLUTION[it].digitToInt() }.toTypedArray()).solve()
        assertEquals(plain.moments.map { it.pattern.effects }, coach(noted).moments.map { it.pattern.effects })
    }

    @Test fun aPuzzleWithSeveralSolutionsGetsNoAdvice() {
        // Two cells of a rectangle open in both ways
        val open = SOLUTION.toCharArray().also { grid -> for (i in 0..80) if (i / 9 in 0..2) grid[i] = '0' }.concatToString()
        val several = coach(Player(givens = open).solve())
        assertFalse(several.usable)
        assertEquals(emptyList(), several.moments)
        assertNotNull(Replay.of(Player(givens = open).solve().finished(), true), "it can still be walked through")
    }

    @Test fun aFinishedBoardHasNothingToSuggest() = assertEquals(emptyList(), coach(Player(start = SOLUTION)).moments)

    @Test fun everyTechniqueHasALesson() = assertTrue(Coach.techniques.toSet() == TechniqueCatalog.courses.map { it.id }.toSet() && PatternFinder.supported.containsAll(Coach.techniques))
}
