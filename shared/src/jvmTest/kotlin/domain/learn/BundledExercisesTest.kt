package domain.learn

import domain.SolutionFinder
import kotlinx.serialization.json.*
import java.io.File
import kotlin.test.*

class BundledExercisesTest {
    private val resources = File("../web/src/jsMain/resources")
    private val exercises = Json.decodeFromString<ExerciseFile>(File(resources, "learn/exercises.json").readText()).exercises

    @Test fun everyPositionIsSound() {
        for (exercise in exercises) {
            assertEquals(emptyList(), problemsOf(exercise), exercise.id)
            assertEquals(exercise.solution, SolutionFinder.uniqueSolution(exercise.givens), exercise.id)
        }
    }

    @Test fun everyCourseHasAnExampleAndFourOtherPositions() {
        assertEquals(TechniqueCatalog.courses.map { it.id }, exercises.map { it.technique }.distinct())
        for ((technique, found) in exercises.groupBy { it.technique })
            assertEquals(listOf("example", "1", "2", "3", "4").map { "$technique/$it" }, found.map { it.id })
        assertEquals(exercises.size, exercises.map { it.values }.distinct().size)
        assertEquals(exercises.size, exercises.map { it.source.puzzleId }.distinct().size)
        for (technique in TechniqueCatalog.courses.map { it.id }.filterNot { it.endsWith("single") })
            assertTrue(exercises.any { it.technique == technique && !it.isExample && it.answers.first().size > 1 }, "$technique has no exercise with several removals")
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

    /** The IDs are in players' learning records. A changed board under a published ID would credit them with another exercise. */
    @Test fun everyTechniqueNamedByAPuzzleIsInTheGuide() {
        val names = File(resources, "puzzles").listFiles()!!.filter { it.extension == "json" }.flatMap { file ->
            Json.parseToJsonElement(file.readText()).jsonObject.getValue("puzzles").jsonArray.flatMap { it.jsonObject["techniques"]?.jsonObject?.keys.orEmpty() }
        }.toSet()
        assertTrue(names.size > 20)
        assertEquals(emptyList(), names.filter { TechniqueCatalog.ofSolver(it) == null })
    }

    @Test fun publishedPositionsNeverChange() {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        for (exercise in exercises) digest.update("${exercise.id}:${exercise.values}:${exercise.candidates}:${exercise.scope}:${exercise.accepted}\n".toByteArray())
        assertEquals("b59e58f5f947ce826459a412abfd9cba6ea215a0dcb156fd99af0387ed0ef533", digest.digest().joinToString("") { "%02x".format(it) })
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
