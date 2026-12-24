package domain

import kotlin.test.*

class SolutionFinderTest {
    private val solved = "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
    private val puzzle = "530070000600195000098000060800060003400803001700020006060000280000419005000080079"

    @Test fun findsTheOnlySolution() {
        assertEquals(solved, SolutionFinder.uniqueSolution(puzzle))
        assertEquals(solved, SolutionFinder.uniqueSolution(puzzle.replace('0', '.')))
        assertEquals(solved, SolutionFinder.uniqueSolution(solved))
    }

    @Test fun refusesToPickOneOfSeveralSolutions() {
        assertNull(SolutionFinder.uniqueSolution("0".repeat(81)))
        assertNull(SolutionFinder.uniqueSolution("1" + "0".repeat(80)))
    }

    @Test fun rejectsContradictoryMalformedAndUnsolvablePuzzles() {
        assertNull(SolutionFinder.uniqueSolution("11" + "0".repeat(79)))
        assertNull(SolutionFinder.uniqueSolution("12345678x" + "0".repeat(72)))
        assertNull(SolutionFinder.uniqueSolution("123"))
        // R1C9 must be 9, but column 9 already has one.
        assertNull(SolutionFinder.uniqueSolution("123456780" + "000000009" + "0".repeat(63)))
    }

    @Test fun settlesSparsePuzzlesWithinTheDefaultBudget() {
        for (sparse in listOf(
            "000000013000030080070000000000206000030000900000010000600500204000400700100000000",
            "000000012050400000000000030700600400001000000000080000920000800000510700000003000"
        )) assertNotNull(SolutionFinder.uniqueSolution(sparse), sparse)
    }

    @Test fun givesUpInsteadOfSearchingWithoutLimit() {
        assertNull(SolutionFinder.uniqueSolution(puzzle, maxNodes = 3))
    }
}
