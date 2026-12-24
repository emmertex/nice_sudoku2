package domain.learn

import kotlin.test.*

/** Every shipped exercise, answered in every way that matters. */
class PracticeTest {
    private val exercises = publishedExercises()
    private fun one(id: String) = exercises.single { it.id == id }

    @Test fun everyExerciseCanBeSolvedInAnyOrder() {
        for (exercise in exercises) for (order in listOf(exercise.answers.first().toList(), exercise.answers.first().reversed())) {
            val session = PracticeSession(exercise, fresh = true)
            order.forEach { assertTrue(session.toggle(it), exercise.id) }
            assertEquals(Verdict.Correct, session.submit(), exercise.id)
            assertTrue(session.alone, exercise.id)
            // Nothing changes a solved exercise, nor its credit
            session.reveal()
            assertFalse(session.toggle(order.first()))
            session.clear()
            session.undo()
            assertTrue(session.solved && session.alone)
            assertEquals(exercise.answers.first(), session.answer)
        }
    }

    @Test fun anIncompleteAnswerTellsHowMuchIsRight() {
        for (exercise in exercises.filter { it.answers.first().size > 1 }) {
            val marks = exercise.answers.first().toList()
            val session = PracticeSession(exercise, fresh = true)
            session.toggle(marks.first())
            assertEquals(Verdict.Partial(1, marks.size), session.submit(), exercise.id)
            marks.drop(1).forEach { session.toggle(it) }
            assertEquals(Verdict.Correct, session.submit())
            assertFalse(session.alone, "the first submission was not the whole answer")
        }
    }

    @Test fun everyOtherCandidateIsRejectedAndNeverCalledAMistake() {
        for (exercise in exercises) {
            val at = exercise.position()
            val answer = exercise.answers.first()
            for (cell in 0..80) for (digit in at.candidates[cell]) {
                val mark = Mark(cell, digit)
                if (mark in answer) continue
                val verdict = judge(exercise, if (exercise.places) setOf(mark) else answer + mark)
                when (verdict) {
                    is Verdict.OtherMove -> {
                        // Only said of moves that are really valid
                        assertEquals(mark, verdict.mark)
                        assertEquals(exercise.places, exercise.solution[cell].digitToInt() == digit, "${exercise.id}: $verdict")
                        assertNotEquals(exercise.technique, verdict.technique)
                    }
                    is Verdict.PatternCell -> assertTrue(cell in exercise.roles.cells, "${exercise.id}: $verdict")
                    is Verdict.NotSeen -> assertTrue(exercise.pattern().cells.let { if (exercise.technique == "xy-wing") it.drop(1) else if (exercise.pattern().links.isNotEmpty()) exercise.pattern().links.map { link -> link.free } else it }.any { !sees(it, cell) }, "${exercise.id}: $verdict")
                    is Verdict.Unproven -> assertEquals(mark, verdict.mark)
                    else -> fail("${exercise.id}: $mark was accepted")
                }
            }
        }
    }

    @Test fun theLookalikeOfEachLessonIsNotAnAnswer() {
        for (exercise in exercises.filter { it.isExample }) {
            val miss = exercise.nearMiss!!
            val at = exercise.position()
            for (cell in miss.cells) for (digit in miss.digits) if (at.has(cell, digit) && Mark(cell, digit) !in exercise.answers.first())
                assertNotEquals(Verdict.Correct, judge(exercise, setOf(Mark(cell, digit))), exercise.id)
        }
    }

    @Test fun anotherValidMoveIsNamedAsSuch() {
        val exercise = one("hidden-single/1")
        val other = PatternFinder.find("naked-single", exercise.position()).first { it.placements != exercise.answers.first() }.placements.single()
        assertEquals(Verdict.OtherMove(other, "naked-single"), judge(exercise, setOf(other)))
    }

    @Test fun anyOfSeveralAcceptedAnswersIsRight() {
        val exercise = one("naked-pair/1")
        val other = listOf(MarkData(80, 9))
        val both = exercise.copy(accepted = exercise.accepted + listOf(other))
        assertEquals(Verdict.Correct, judge(both, setOf(Mark(80, 9))))
        assertEquals(Verdict.Correct, judge(both, exercise.answers.first()))
    }

    @Test fun helpAndRepeatedAttemptsAreNotSolvedAlone() {
        val exercise = one("naked-single/1")
        val right = exercise.answers.first().single()
        fun solve(fresh: Boolean = true, before: PracticeSession.() -> Unit) = PracticeSession(exercise, fresh).apply { before(); if (right !in answer) toggle(right); submit() }
        assertTrue(solve { }.alone)
        assertTrue(solve { submit() }.alone, "submitting nothing is not an attempt")
        assertFalse(solve { explain() }.alone)
        assertFalse(solve { reveal() }.alone)
        assertFalse(solve(fresh = false) { }.alone)
        val at = exercise.position()
        val wrong = (0..80).firstNotNullOf { cell -> at.candidates[cell].firstOrNull { Mark(cell, it) != right }?.let { Mark(cell, it) } }
        val second = solve { toggle(wrong); submit() }
        assertTrue(second.solved)
        assertFalse(second.alone)
        assertEquals(2, second.submissions)
    }

    @Test fun undoAndClearStepThroughTheAnswer() {
        val exercise = one("naked-pair/1")
        val (a, b) = exercise.answers.first().distinctBy { it.cell }
        val session = PracticeSession(exercise, true)
        assertFalse(session.canUndo)
        session.toggle(a); session.toggle(b); session.clear(a.cell)
        assertEquals(setOf(b), session.answer)
        session.undo()
        assertEquals(setOf(a, b), session.answer)
        session.clear(); session.clear()
        assertEquals(emptySet(), session.answer)
        session.undo(); session.undo(); session.undo()
        assertEquals(emptySet(), session.answer)
        assertFalse(session.canUndo)
        // Only candidates can be chosen, and a placement has one answer
        val filled = exercise.values.indexOfFirst { it != '0' }
        assertFalse(session.toggle(Mark(filled, exercise.values[filled].digitToInt())))
        val single = PracticeSession(one("hidden-single/1"), true)
        val cell = one("hidden-single/1").roles.cells.first()
        val (x, y) = single.exercise.position().candidates[cell].toList()
        single.toggle(Mark(cell, x)); single.toggle(Mark(cell, y))
        assertEquals(setOf(Mark(cell, y)), single.answer)
    }

    @Test fun theNextExerciseIsNotTheSameOne() {
        val pool = exercises.filter { it.technique == "x-wing" && !it.isExample }
        val tried = mutableMapOf<String, ExerciseHistory>()
        var current: Exercise? = null
        val seen = List(6) { step -> nextExercise(pool, current, { tried[it.id] ?: ExerciseHistory() })!!.also { current = it; tried[it.id] = ExerciseHistory(true, step) }.id }
        assertEquals(6, seen.toSet().size)
        // All solved: the one that was solved longest ago
        assertEquals(seen.first(), nextExercise(pool, current, { tried[it.id]!! })!!.id)
        assertEquals(pool[0], nextExercise(pool.take(1), pool[0], { ExerciseHistory() }), "the only one may repeat")
        assertNull(nextExercise(emptyList(), null, { ExerciseHistory() }))
        val mixed = pool + exercises.filter { it.technique == "pointing" && !it.isExample }
        assertEquals("pointing", nextExercise(mixed, pool[0], { ExerciseHistory() }, mixed = true)!!.technique)
    }

    @Test fun recognisingTheTechniqueIsPartOfTheAnswer() {
        val exercise = one("skyscraper/1")
        val choices = recognitionChoices(exercise)
        val wrong = choices.first { it != exercise.technique }
        fun session(fresh: Boolean = true) = PracticeSession(exercise, fresh, choices)
        fun PracticeSession.solve() = apply { exercise.answers.first().forEach { assertTrue(toggle(it)) }; submit() }
        fun PracticeSession.pick(technique: String) = also { choose(technique); identify() }

        val before = session()
        assertFalse(before.toggle(exercise.answers.first().first()), "no move before the technique is known")
        assertEquals(Verdict.Empty, before.submit())
        assertNull(before.identify(), "submitting nothing is not an attempt")
        before.choose("nonsense"); assertNull(before.choice)
        assertEquals(AttemptResult.ALONE, before.pick(exercise.technique).solve().result)

        val second = session().pick(wrong)
        assertFalse(second.identified)
        second.choose(wrong); assertNull(second.choice, "a choice ruled out cannot be made again")
        assertEquals(AttemptResult.HELPED, second.pick(exercise.technique).solve().result)
        assertEquals(AttemptResult.HELPED, session().apply { tell() }.solve().result)
        assertEquals(AttemptResult.HELPED, session().apply { reveal() }.solve().result)
        assertEquals(AttemptResult.REPEATED, session(fresh = false).pick(exercise.technique).solve().result)
        // Looking at the explanation afterwards changes nothing
        assertEquals(AttemptResult.REPEATED, session(fresh = false).pick(exercise.technique).solve().apply { explain(); reveal() }.result)
    }
}
