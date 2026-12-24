package domain

import java.io.File
import kotlin.test.*

class BundledPuzzleSolutionTest {
    /** Mistakes are only counted against a proven solution, so the search must settle every shipped puzzle in budget. */
    @Test fun everyBundledPuzzleIsProvenToHaveItsStoredSolution() {
        val entry = Regex(""""givens":"([\d.]{81})","solution":"(\d{81})"""")
        val puzzles = File("../web/src/jsMain/resources/puzzles").listFiles()!!.filter { it.extension == "json" }
            .flatMap { file -> entry.findAll(file.readText()).map { file.name to it.groupValues } }
        assertTrue(puzzles.size > 800, "found ${puzzles.size}")
        for ((file, groups) in puzzles) assertEquals(groups[2], SolutionFinder.uniqueSolution(groups[1]), "$file ${groups[1]}")
    }
}
