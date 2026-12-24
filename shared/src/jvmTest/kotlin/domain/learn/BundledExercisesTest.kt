package domain.learn

import domain.SolutionFinder
import kotlinx.serialization.json.*
import java.io.File
import kotlin.test.*

class BundledExercisesTest {
    private val resources = File("../web/src/jsMain/resources")
    private val exercises = publishedExercises(resources)

    @Test fun everyPositionIsSound() {
        for (exercise in exercises) {
            assertEquals(emptyList(), problemsOf(exercise), exercise.id)
            assertEquals(exercise.solution, SolutionFinder.uniqueSolution(exercise.givens), exercise.id)
        }
    }

    @Test fun everyCourseHasAnExampleAndSixOtherPositions() {
        assertEquals(TechniqueCatalog.courses.map { it.id }.toSet(), exercises.map { it.technique }.toSet())
        assertEquals(16, TechniqueCatalog.courses.size)
        for ((technique, found) in exercises.groupBy { it.technique })
            assertEquals(listOf("example", "1", "2", "3", "4", "5", "6").map { "$technique/$it" }, found.map { it.id })
        assertEquals(exercises.size, exercises.map { it.values }.distinct().size)
        assertEquals(exercises.size, exercises.map { it.source.puzzleId }.distinct().size)
        for (technique in TechniqueCatalog.courses.map { it.id }.filterNot { it.endsWith("single") || it == "two-string-kite" })
            assertTrue(exercises.any { it.technique == technique && !it.isExample && it.answers.first().size > 1 }, "$technique has no exercise with several removals")
    }

    @Test fun advancedPositionsShowWhatTheirLessonsTeach() {
        fun all(technique: String) = exercises.filter { it.technique == technique }
        for (technique in listOf("swordfish", "skyscraper", "x-wing"))
            assertEquals(setOf(HouseType.ROW, HouseType.COLUMN), all(technique).map { it.roles.houses.first().type }.toSet(), "$technique in both directions")
        assertTrue(all("swordfish").first().roles.cells.size < 9, "the example has gaps")
        assertTrue(all("naked-quadruple").first().let { e -> e.roles.cells.all { Exercise.digitsOf(e.candidates[it]).size < 4 } }, "no cell of the example has all four digits")
        for (technique in listOf("hidden-triple", "naked-quadruple", "hidden-quadruple"))
            assertEquals(3, all(technique).map { it.scope.house!!.type }.toSet().size, "$technique in rows, columns and boxes")
        for (exercise in all("skyscraper") + all("two-string-kite")) {
            val at = exercise.position()
            val (a, b) = exercise.pattern().links
            for (link in listOf(a, b)) assertEquals(setOf(link.joined, link.free), at.places(link.house, exercise.scope.digit!!).toSet(), exercise.id)
            assertTrue(exercise.roles.covers.single().house.cells.containsAll(listOf(a.joined, b.joined)))
            assertTrue(exercise.answers.flatten().all { sees(it.cell, a.free) && sees(it.cell, b.free) })
        }
    }

    /** A second look at each technique that does not use PatternFinder: only solutions of the pattern itself are counted. */
    @Test fun everyRemovalFollowsFromThePatternAlone() {
        for (exercise in exercises.filterNot { it.places }) {
            val at = exercise.position()
            val pattern = exercise.pattern()
            for (target in exercise.answers.flatten()) {
                // Suppose the removed candidate were true, and look only at the cells and houses that the pattern names
                val digits = pattern.digits
                val free = (0..80).associateWith { cell -> at.candidates[cell].filter { digit -> cell != target.cell && !(digit == target.digit && sees(cell, target.cell)) }.toSet() }
                val cells = pattern.cells.filter { it != target.cell }
                fun fill(left: List<Int>, taken: Map<Int, Int>): Boolean = left.isEmpty() || free.getValue(left.first()).any { digit ->
                    taken.none { (cell, other) -> other == digit && sees(cell, left.first()) } && fill(left.drop(1), taken + (left.first() to digit))
                }
                /** Whether every pair of house and digit can still have a place, no two in cells that see each other. */
                fun seat(left: List<Pair<House, Int>>, taken: Map<Int, Int>): Boolean = left.isEmpty() || left.first().let { (house, digit) ->
                    house.cells.any { cell -> digit in free.getValue(cell) && taken.none { (at, other) -> if (at == cell) other != digit else other == digit && sees(at, cell) } && seat(left.drop(1), taken + (cell to digit)) }
                }
                val possible = when {
                    exercise.technique.startsWith("naked-") || exercise.technique.endsWith("-wing") && exercise.technique != "x-wing" -> fill(cells, emptyMap())
                    else -> seat(pattern.houses.flatMap { house -> digits.map { house to it } }, mapOf(target.cell to target.digit))
                }
                assertFalse(possible, "${exercise.id}: $target could be true as far as the pattern goes")
            }
        }
    }

    @Test fun recognitionQuestionsHaveOneRightAnswer() {
        for (exercise in exercises.filterNot { it.isExample }) {
            val choices = recognitionChoices(exercise)
            assertTrue(choices.size in 3..4, "${exercise.id}: $choices")
            assertTrue(exercise.technique in choices)
            assertEquals(choices, TechniqueCatalog.courses.map { it.id }.filter { it in choices }, "the order gives nothing away")
            // None of the others could be used for what the question names
            for (other in choices - exercise.technique) for (pattern in PatternFinder.find(other, exercise.position())) {
                exercise.scope.digit?.let { digit -> assertTrue(pattern.effects.none { it.digit == digit }, "${exercise.id}: $other") }
                exercise.scope.house?.let { house -> assertTrue(pattern.effects.none { it.cell in house.house.cells }, "${exercise.id}: $other") }
            }
        }
    }

    @Test fun everyPositionComesFromThePuzzleItNames() {
        for (exercise in exercises) {
            val (category, number) = exercise.source.puzzleId.split('_')
            val puzzle = Json.parseToJsonElement(File(resources, "puzzles/$category.json").readText()).jsonObject.getValue("puzzles").jsonArray
                .map { it.jsonObject }.single { it.getValue("puzzleId").jsonPrimitive.content == number }
            fun text(key: String) = puzzle.getValue(key).jsonPrimitive.content
            assertEquals(listOf(text("givens").replace('.', '0'), text("solution"), text("author")), listOf(exercise.givens, exercise.solution, exercise.source.attribution))
        }
    }

    @Test fun everyTechniqueNamedByAPuzzleIsInTheGuide() {
        val names = File(resources, "puzzles").listFiles()!!.filter { it.extension == "json" }.flatMap { file ->
            Json.parseToJsonElement(file.readText()).jsonObject.getValue("puzzles").jsonArray.flatMap { it.jsonObject["techniques"]?.jsonObject?.keys.orEmpty() }
        }.toSet()
        assertTrue(names.size > 20)
        assertEquals(emptyList(), names.filter { TechniqueCatalog.ofSolver(it) == null })
    }

    /** The IDs are in players' learning records. A changed board under a published ID would credit them with another exercise. */
    @Test fun publishedPositionsNeverChange() {
        fun sha(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        // The IDs with everything an answer is judged by, as in 1.7
        val first = exercises.take(50).joinToString("") { "${it.id}:${it.values}:${it.candidates}:${it.scope}:${it.accepted}\n" }
        assertEquals("b59e58f5f947ce826459a412abfd9cba6ea215a0dcb156fd99af0387ed0ef533", sha(first.toByteArray()))
        // Files are frozen as a whole. Add another one instead of changing these
        assertEquals(listOf(
            "exercises.json" to "5b611889e64f2355758beeb1554a35bdf05694c8781c0d6aa0900d1215010e6b",
            "exercises-2.json" to "ea760cb6b8637d6ecc99d30fee9d2760b6b8a26736684f11bcfb646d0b0e1799"
        ), exerciseFiles(resources).map { it.name to sha(it.readBytes()) })
    }

    @Test fun aSpoiledPositionIsNoticed() {
        fun one(id: String) = exercises.single { it.id == id }
        val wing = one("xy-wing/example")
        val hinge = wing.roles.cells.first()
        // A third candidate in the hinge, and it is no wing
        val spare = wing.position().let { at -> (at.allowed(hinge) - at.candidates[hinge]).firstOrNull() }
        if (spare != null) assertTrue(problemsOf(wing.copy(candidates = wing.candidates.toMutableList().also { it[hinge] = it[hinge] or (1 shl (spare - 1)) })).isNotEmpty())
        assertTrue(problemsOf(wing.copy(roles = wing.roles.copy(cells = wing.roles.cells.reversed()))).any { "not there" in it })
        for (exercise in exercises) {
            val answer = exercise.accepted.first()
            val right = answer.map { it.cell }.first { exercise.values[it] == '0' }
            val solution = exercise.solution[right].digitToInt()
            assertTrue(problemsOf(exercise.copy(accepted = listOf(answer + MarkData(right, if (exercise.places) solution % 9 + 1 else solution)))).isNotEmpty(), exercise.id)
            assertTrue(problemsOf(exercise.copy(accepted = listOf(answer.drop(1)))).isNotEmpty(), exercise.id)
            // Without the candidates that the answer removes there is nothing left to find
            if (!exercise.places) assertTrue(problemsOf(exercise.copy(candidates = exercise.candidates.mapIndexed { cell, mask ->
                answer.filter { it.cell == cell }.fold(mask) { left, mark -> left and (1 shl (mark.digit - 1)).inv() }
            })).isNotEmpty(), exercise.id)
        }
    }
}
