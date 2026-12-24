package service.hint

import domain.learn.*
import dto.CellDto
import dto.GridDto
import kotlinx.serialization.json.Json
import service.hint.converters.techniqueMatchToDto
import service.hint.helpers.dtoToBasicGrid
import sudoku.DataStorage.BasicGrid
import sudoku.DataStorage.SBRCGrid
import sudoku.Solvingtech.*
import java.io.File
import java.util.BitSet
import kotlin.test.*

/** The practice positions of the Learn screen, compared with what the solver finds on the very same pencil marks. */
class ExerciseSolverTest {
    private val exercises = listOf("exercises", "exercises-2").flatMap { name ->
        Json.decodeFromString<ExerciseFile>(File("../web/src/jsMain/resources/learn/$name.json").readText()).exercises
    }
    /** What only the full search looks for: wings, fish of three lines and patterns of two strong links. */
    private val searched = setOf(Family.WINGS, Family.FISH, Family.SINGLE_DIGIT)

    private fun Exercise.grid(): BasicGrid = dtoToBasicGrid(GridDto((0..80).map { cell ->
        val value = values[cell].digitToInt()
        CellDto(cell, value.takeIf { it != 0 }, Exercise.digitsOf(candidates[cell]), givens[cell] != '0')
    }))

    /** What the solver would do for this technique: every match of it, not only the first few. */
    private fun solverEffects(exercise: Exercise): Map<String, List<Set<Mark>>> {
        val grid = exercise.grid()
        for (cell in 0..80) if (exercise.values[cell] == '0')
            assertEquals(Exercise.digitsOf(exercise.candidates[cell]), (1..9).filter { grid.hasCandidate(cell, it - 1) }.toSet(), "${exercise.id}: the solver sees other marks")
        val chains = AlternatingInferenceChain2.TECHNIQUE
        val depth = chains.maxBreadth
        chains.setMaxbreadth(4)
        val matches = try {
            if (TechniqueCatalog.byId(exercise.technique)!!.family in searched) FindAll.invoke(SBRCGrid(grid)) else FindBasics.invoke(SBRCGrid(grid), false)
        } finally { chains.setMaxbreadth(depth) }
        return matches.entries.flatMap { (technique, found) ->
            val id = TechniqueCatalog.ofSolver(technique.getName())?.id
            found.map { match ->
                val dto = techniqueMatchToDto("test", technique, match, exercise.values)
                // Along with a placement, the solver lists the marks that disappear with it
                (id ?: technique.getName()) to dto.solvedCells.map { Mark(it.cell, it.digit) }
                    .ifEmpty { dto.eliminations.flatMap { e -> e.cells.map { Mark(it, e.digit) } } }.toSet()
            }
        }.groupBy({ it.first }, { it.second })
    }

    @Test fun `the solver finds the technique with the same result in every position`() {
        assertEquals(112, exercises.size)
        val problems = exercises.mapNotNull { exercise ->
            val found = solverEffects(exercise)
            val same = found[exercise.technique].orEmpty()
            // Every accepted answer, not just the first
            exercise.answers.filter { it !in same }.takeIf { it.isNotEmpty() }?.let { missing ->
                "${exercise.id}: expected $missing, solver has $same; others with this result: ${found.filterValues { all -> missing.any { it in all } }.keys}"
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }
}
