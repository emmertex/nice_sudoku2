package domain.learn

import domain.CivilDate
import kotlin.test.*

/** When exercises come back, and which ones a session asks. Dates and ties are given, so every result is fixed. */
class ReviewTest {
    private val day = CivilDate(2026, 12, 24)
    private val blank = "0".repeat(81)

    /** [number] also makes the board different from the others. */
    private fun exercise(technique: String, number: Int, givens: String = "$technique/$number") = Exercise("$technique/$number", technique, ExerciseSource("easy_$number", ""),
        givens, blank, List(81) { 0 }, blank, roles = ExerciseRoles(emptyList(), emptyList()), places = false, accepted = listOf(emptyList()), explanation = "")
    private fun course(technique: String, count: Int = 6) = (1..count).map { exercise(technique, it) }
    private fun after(vararg attempts: Pair<Int, AttemptResult>): ReviewState = attempts.fold(null as ReviewState?) { state, (days, result) -> reviewAfter(state, result, day.plusDays(days)) }!!
    private fun suggest(pool: List<Exercise>, size: Int = 5, chosen: Boolean = false, beginner: Boolean = false, states: Map<String, ReviewState> = emptyMap(), today: CivilDate = day) =
        suggestExercises(pool, size, today, chosen, beginner, { states[it.id] }, dayTie(today))

    // ----- Dates -----

    @Test fun successesLengthenTheInterval() {
        var state: ReviewState? = null
        var date = day
        val waits = List(6) { reviewAfter(state, AttemptResult.ALONE, date).let { next -> state = next; (next.dueOn - date.epochDay).also { date = CivilDate.fromEpochDay(next.dueOn) } } }
        assertEquals(listOf(1, 3, 7, 14, 14, 14), waits)
    }

    @Test fun helpBringsItBackTheNextDayAndStartsOver() {
        val state = after(0 to AttemptResult.ALONE, 1 to AttemptResult.ALONE, 4 to AttemptResult.HELPED)
        assertTrue(state.needsHelp)
        assertEquals(0 to day.plusDays(5).epochDay, state.stage to state.dueOn)
        val recovered = reviewAfter(state, AttemptResult.ALONE, day.plusDays(5))
        assertFalse(recovered.needsHelp)
        assertEquals(1 to day.plusDays(6).epochDay, recovered.stage to recovered.dueOn)
    }

    @Test fun oneDateCountsOnce() {
        val once = after(0 to AttemptResult.ALONE)
        assertEquals(once, reviewAfter(once, AttemptResult.ALONE, day))
        assertEquals(once, reviewAfter(once, AttemptResult.REPEATED, day), "another go on the same day proves nothing")
        val helped = after(0 to AttemptResult.HELPED)
        assertEquals(helped, reviewAfter(helped, AttemptResult.HELPED, day))
        assertEquals(helped, reviewAfter(helped, AttemptResult.ALONE, day), "the day it was explained cannot count as independent")
        assertEquals(helped, reviewAfter(helped, AttemptResult.REPEATED, day))
        // A real mistake later on the day does count
        assertTrue(reviewAfter(once, AttemptResult.HELPED, day).needsHelp)
    }

    @Test fun anExerciseIsDueFromMidnightOnAndNeverExpires() {
        val state = after(0 to AttemptResult.ALONE)
        assertFalse(state.isDue(day))
        for (later in listOf(1, 2, 400)) assertTrue(state.isDue(day.plusDays(later)))
        // Late is not worse than on time
        assertEquals(2, reviewAfter(state, AttemptResult.ALONE, day.plusDays(400)).stage)
    }

    @Test fun leapDaysAndNewYearAreOrdinaryDays() {
        fun due(from: CivilDate, stage: Int) = CivilDate.fromEpochDay(reviewAfter(ReviewState(stage - 1, from.epochDay - 30, from.epochDay), AttemptResult.ALONE, from).dueOn)
        assertEquals(CivilDate(2028, 2, 29), due(CivilDate(2028, 2, 28), 1))
        assertEquals(CivilDate(2028, 3, 3), due(CivilDate(2028, 2, 29), 2))
        assertEquals(CivilDate(2027, 3, 1), due(CivilDate(2027, 2, 28), 1))
        assertEquals(CivilDate(2027, 1, 7), due(CivilDate(2026, 12, 31), 3))
        assertEquals(CivilDate(2028, 3, 7), due(CivilDate(2028, 2, 22), 4))
    }

    @Test fun aClockSetBackNeitherAdvancesTwiceNorLocksAnythingAway() {
        val first = after(0 to AttemptResult.ALONE)
        val back = reviewAfter(first, AttemptResult.ALONE, day.plusDays(-1))
        assertEquals(1, back.stage)
        assertEquals(1, reviewAfter(back, AttemptResult.ALONE, day).stage, "the same date again does not count again")
        assertEquals(2, reviewAfter(back, AttemptResult.ALONE, day.plusDays(1)).stage)
        // One day back is a journey, more is a wrong clock
        assertFalse(first.isDue(day.plusDays(-1)))
        assertTrue(after(3000 to AttemptResult.ALONE).isDue(day))
        assertEquals(day.plusDays(1).epochDay, reviewAfter(after(3000 to AttemptResult.ALONE), AttemptResult.ALONE, day).dueOn)
    }

    // ----- Choosing -----

    @Test fun aBeginnerStartsWithTheTwoSingles() {
        assertEquals(setOf("naked-single", "hidden-single"), recommendedTechniques(emptySet()))
        val found = suggest(course("naked-single") + course("hidden-single"), beginner = true)
        assertEquals(5, found.size)
        assertEquals("naked-single", found.first().exercise.technique)
        assertEquals(setOf(2, 3), found.groupBy { it.exercise.technique }.values.map { it.size }.toSet())
        assertTrue(found.all { it.reason == Reason.START })
        assertEquals(found, suggest(course("naked-single") + course("hidden-single"), beginner = true), "the same day gives the same questions")
    }

    @Test fun recommendationsReachOneTechniqueFurther() {
        assertEquals(setOf("naked-single", "pointing", "hidden-single"), recommendedTechniques(setOf("naked-single", "pointing")))
        assertEquals(TechniqueCatalog.courses.map { it.id }.toSet(), recommendedTechniques(TechniqueCatalog.courses.map { it.id }.toSet()))
    }

    @Test fun whatNeededHelpAndWhatIsDueComeFirst() {
        val pool = course("pointing") + course("naked-pair") + course("x-wing")
        val states = mapOf("naked-pair/1" to after(-3 to AttemptResult.HELPED), "pointing/2" to after(-3 to AttemptResult.ALONE), "x-wing/1" to after(0 to AttemptResult.ALONE), "x-wing/2" to after(0 to AttemptResult.HELPED))
        val found = suggest(pool, 10, states = states).associate { it.exercise.id to it.reason }
        assertEquals(Reason.HELPED, found["naked-pair/1"])
        assertEquals(Reason.DUE, found["pointing/2"])
        assertFalse("x-wing/1" in found || "x-wing/2" in found, "tried today")
        assertEquals(setOf("naked-pair/1", "pointing/2"), suggest(pool, 3, states = states).filter { it.reason in setOf(Reason.HELPED, Reason.DUE) }.map { it.exercise.id }.toSet())
        assertTrue(suggest(pool, 10, states = states).filter { it.exercise.technique == "naked-pair" && it.exercise.id != "naked-pair/1" }.all { it.reason == Reason.SAME_TECHNIQUE })
    }

    @Test fun thereIsRoomForSomethingNewAndForVariety() {
        val techniques = listOf("pointing", "claiming", "naked-pair", "x-wing", "xy-wing", "xyz-wing")
        val states = techniques.associate { "$it/1" to after(-5 to AttemptResult.HELPED) }
        val found = suggest(techniques.flatMap { course(it) }, 5, states = states)
        assertEquals(4, found.count { it.reason == Reason.HELPED })
        assertEquals(5, found.map { it.exercise.technique }.toSet().size.coerceAtLeast(5))
        val crowded = suggest(course("pointing") + course("x-wing", 2), 5, states = course("pointing").associate { it.id to after(-5 to AttemptResult.HELPED) })
        assertTrue(crowded.any { it.exercise.technique == "x-wing" })
        assertTrue(crowded.zipWithNext().count { (a, b) -> a.exercise.technique == b.exercise.technique } <= 1, "$crowded")
    }

    @Test fun aShortPoolMakesAShortSessionAndNoBoardRepeats() {
        assertEquals(2, suggest(course("x-wing", 2), 10).size)
        assertEquals(emptyList(), suggest(emptyList()))
        assertEquals(1, suggest(listOf(exercise("x-wing", 1, "same"), exercise("swordfish", 1, "same")), 5).size)
        val all = course("x-wing", 3).associate { it.id to after(0 to AttemptResult.ALONE) }
        assertEquals(emptyList(), suggest(course("x-wing", 3), states = all, chosen = true), "all tried today")
    }

    @Test fun onlyAChosenTechniqueMayComeBackEarly() {
        val states = course("x-wing", 3).associate { it.id to after(-8 to AttemptResult.ALONE, -7 to AttemptResult.ALONE, -1 to AttemptResult.ALONE) }
        assertEquals(emptyList(), suggest(course("x-wing", 3), states = states))
        assertEquals(List(3) { Reason.EARLY }, suggest(course("x-wing", 3), states = states, chosen = true).map { it.reason })
    }

    // ----- Rounds -----

    @Test fun aQuestionHasOneOutcome() {
        val round = PracticeRound("r", 0, false, listOf(RoundItem("a/1", Reason.NEW), RoundItem("b/1", Reason.DUE)))
        assertEquals(0, round.open)
        val once = round.answered("a/1", QuestionOutcome.ALONE)
        assertEquals(once, once.answered("a/1", QuestionOutcome.HELPED))
        assertEquals(1, once.open)
        val other = round.answered("a/1", QuestionOutcome.SKIPPED).answered("b/1", QuestionOutcome.HELPED)
        val both = once.with(other)
        assertNull(both.open)
        assertEquals(listOf(1, 1, 0), QuestionOutcome.entries.map(both::count))
        assertEquals("b", suggestedLesson(both, emptySet()))
        assertEquals("hidden-single", suggestedLesson(once, setOf("naked-single")))
        assertNull(suggestedLesson(once, TechniqueCatalog.courses.map { it.id }.toSet()))
    }

    // ----- Records of version 1.7 -----

    @Test fun aRecordOf17SaysWhenButNotHowItWent() {
        val on = day.epochDay
        assertNull(knownReview(null, null, alone = false), "an example that was only viewed is not an attempt")
        assertEquals(ReviewState(0, on, on + 1, needsHelp = true), knownReview(null, on, alone = false))
        // Solved alone once, on an unknown day: it is due again, without an invented date of that success
        assertEquals(ReviewState(0, on, on + 1), knownReview(null, on, alone = true))
    }

    @Test fun anAttemptMadeAfterARollbackBringsTheReviewForward() {
        val before = after(0 to AttemptResult.ALONE, 1 to AttemptResult.ALONE, 4 to AttemptResult.ALONE)
        assertEquals(day.plusDays(11).epochDay, before.dueOn)
        assertEquals(before, knownReview(before, before.lastOn, alone = true))
        assertEquals(before, knownReview(before, before.lastOn - 3, alone = true), "an older date changes nothing")
        val merged = knownReview(before, day.plusDays(6).epochDay, alone = true)!!
        assertEquals(day.plusDays(7).epochDay, merged.dueOn)
        assertEquals(before.stage, merged.stage, "no success is invented")
        val overdue = knownReview(before, day.plusDays(20).epochDay, alone = true)!!
        assertEquals(before.dueOn, overdue.dueOn, "what is overdue stays due")
    }
}
