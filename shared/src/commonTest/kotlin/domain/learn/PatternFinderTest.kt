package domain.learn

import kotlin.test.*

/** Patterns on bare boards: only the named cells are restricted, all others can take every digit. */
class PatternFinderTest {
    private fun cell(name: String) = (name[1].digitToInt() - 1) * 9 + name[3].digitToInt() - 1
    private fun cells(vararg names: String) = names.map(::cell).toSet()

    private fun board(marks: Map<String, String>, without: Map<Int, List<String>> = emptyMap()): Position {
        val candidates = List(81) { (1..9).toMutableSet() }
        for ((name, digits) in marks) candidates[cell(name)].retainAll(digits.map { it.digitToInt() }.toSet())
        for ((digit, names) in without) for (name in names) candidates[cell(name)].remove(digit)
        return Position(List(81) { 0 }, candidates)
    }

    private fun row(row: Int, except: List<Int>) = (1..9).filter { it !in except }.map { "R${row}C$it" }
    private fun removed(technique: String, at: Position, digit: Int? = null) =
        PatternFinder.find(technique, at).flatMap { it.eliminations }.filter { digit == null || it.digit == digit }.map { it.cell }.toSet()

    @Test fun nakedSingle() {
        assertEquals(setOf(Mark(cell("R5C5"), 4)), PatternFinder.find("naked-single", board(mapOf("R5C5" to "4"))).single().placements)
        assertTrue(PatternFinder.find("naked-single", board(mapOf("R5C5" to "47"))).isEmpty())
    }

    @Test fun hiddenSingleIsTheOnlyPlaceInAHouse() {
        val at = board(emptyMap(), mapOf(6 to row(4, listOf(8))))
        val found = PatternFinder.find("hidden-single", at).single()
        assertEquals(setOf(Mark(cell("R4C8"), 6)), found.placements)
        assertEquals(listOf(House(HouseType.ROW, 3)), found.houses)
        assertTrue(PatternFinder.find("hidden-single", board(emptyMap(), mapOf(6 to row(4, listOf(7, 8))))).isEmpty())
        // Alone in its cell it is a naked single
        assertTrue(PatternFinder.find("hidden-single", board(mapOf("R4C8" to "6"), mapOf(6 to row(4, listOf(8))))).isEmpty())
    }

    @Test fun pointingGoesFromTheBoxToTheLineAndClaimingBack() {
        // In box 1 only row 1 has a 5: the rest of row 1 loses it, not the box
        val pointing = board(emptyMap(), mapOf(5 to listOf("R1C3", "R2C1", "R2C2", "R2C3", "R3C1", "R3C2", "R3C3")))
        assertEquals(cells("R1C4", "R1C5", "R1C6", "R1C7", "R1C8", "R1C9"), removed("pointing", pointing))
        assertEquals(emptySet(), removed("claiming", pointing))
        // In row 1 only box 1 has a 5: the rest of box 1 loses it, not the row
        val claiming = board(emptyMap(), mapOf(5 to row(1, listOf(1, 2))))
        assertEquals(cells("R2C1", "R2C2", "R2C3", "R3C1", "R3C2", "R3C3"), removed("claiming", claiming))
        assertEquals(emptySet(), removed("pointing", claiming))
        // Not in one line, or in two boxes
        assertEquals(emptySet(), removed("pointing", board(emptyMap(), mapOf(5 to listOf("R1C2", "R1C3", "R2C1", "R2C3", "R3C1", "R3C2", "R3C3")))))
        assertEquals(emptySet(), removed("claiming", board(emptyMap(), mapOf(5 to row(1, listOf(1, 4))))))
    }

    @Test fun subsets() {
        val row = (1..9).map { "R1C$it" }.toSet()
        assertEquals((row - "R1C1" - "R1C5").map(::cell).toSet(), removed("naked-pair", board(mapOf("R1C1" to "38", "R1C5" to "38"))))
        assertEquals(emptySet(), removed("naked-pair", board(mapOf("R1C1" to "38", "R1C5" to "389"))))
        assertEquals(emptySet(), removed("naked-pair", board(mapOf("R1C1" to "38", "R2C5" to "38"))))
        // A triple needs no cell with all three digits
        assertEquals((row - "R1C1" - "R1C5" - "R1C9").map(::cell).toSet(), removed("naked-triple", board(mapOf("R1C1" to "38", "R1C5" to "89", "R1C9" to "39"))))
        assertEquals(emptySet(), removed("naked-triple", board(mapOf("R1C1" to "38", "R1C5" to "89", "R1C9" to "34"))))
        val hidden = PatternFinder.find("hidden-pair", board(emptyMap(), mapOf(3 to row(1, listOf(2, 7)), 8 to row(1, listOf(2, 7))))).single()
        assertEquals(cells("R1C2", "R1C7"), hidden.cells.toSet())
        assertEquals(setOf(1, 2, 4, 5, 6, 7, 9), hidden.eliminations.map { it.digit }.toSet())
        assertEquals(cells("R1C2", "R1C7"), hidden.eliminations.map { it.cell }.toSet())
        assertTrue(PatternFinder.find("hidden-pair", board(emptyMap(), mapOf(3 to row(1, listOf(2, 7)), 8 to row(1, listOf(2, 7, 9))))).isEmpty())
    }

    @Test fun xWing() {
        val rows = row(2, listOf(3, 7)) + row(6, listOf(3, 7))
        assertEquals((1..9).filter { it != 2 && it != 6 }.flatMap { listOf(cell("R${it}C3"), cell("R${it}C7")) }.toSet(), removed("x-wing", board(emptyMap(), mapOf(4 to rows))))
        assertEquals(emptySet(), removed("x-wing", board(emptyMap(), mapOf(4 to rows - "R6C5"))))
        assertEquals(emptySet(), removed("x-wing", board(emptyMap(), mapOf(4 to row(2, listOf(3, 7)) + row(6, listOf(3, 8))))))
    }

    @Test fun anXyWingRemovesOnlyWhereBothPincersAreSeen() {
        val at = board(mapOf("R5C5" to "12", "R5C9" to "13", "R1C5" to "23"))
        val found = PatternFinder.find("xy-wing", at).single()
        assertEquals(cell("R5C5"), found.cells.first())
        assertEquals(3, found.digits.last())
        assertEquals(setOf(Mark(cell("R1C9"), 3)), found.eliminations)
        // The pincers must see the hinge
        assertEquals(emptySet(), removed("xy-wing", board(mapOf("R5C5" to "12", "R5C9" to "13", "R1C4" to "23"))))
        assertEquals(emptySet(), removed("xy-wing", board(mapOf("R5C5" to "12", "R5C9" to "13", "R1C5" to "13"))))
    }

    @Test fun anXyzWingRemovesOnlyWhereTheHingeIsSeenToo() {
        val at = board(mapOf("R5C5" to "123", "R5C9" to "13", "R4C4" to "23"))
        // R5C4 and R5C6 see all three. R4C7 sees both pincers, but the hinge could still be 3
        assertEquals(cells("R5C4", "R5C6"), removed("xyz-wing", at))
        assertTrue(sees(cell("R4C7"), cell("R4C4")) && sees(cell("R4C7"), cell("R5C9")) && !sees(cell("R4C7"), cell("R5C5")))
        assertEquals(emptySet(), removed("xyz-wing", board(mapOf("R5C5" to "1234", "R5C9" to "13", "R4C4" to "23"))))
    }

    @Test fun aPatternThatRemovesNothingIsNotReported() {
        val at = board(mapOf("R1C1" to "38", "R1C5" to "38"), mapOf(3 to row(1, listOf(1, 5)), 8 to row(1, listOf(1, 5))))
        assertTrue(PatternFinder.find("naked-pair", at).isEmpty())
    }
}

class TechniqueCatalogTest {
    @Test fun everyNameLeadsToOneEntry() {
        assertEquals(TechniqueCatalog.entries.size, TechniqueCatalog.entries.map { it.id }.toSet().size)
        val names = TechniqueCatalog.entries.flatMap { entry -> entry.solverNames.map { it to entry.id } }
        assertEquals(emptyMap(), names.groupBy { it.first }.filterValues { it.size > 1 })
        assertEquals("naked-pair", TechniqueCatalog.ofSolver("Naked Pairs")?.id)
        assertEquals("claiming", TechniqueCatalog.ofSolver("Claiming Candidates")?.id)
        assertEquals("pointing", TechniqueCatalog.ofSolver("Pointing Candidates")?.id)
        assertNull(TechniqueCatalog.ofSolver("Finned"))
    }

    @Test fun everyCourseCanBeChecked() {
        assertEquals(10, TechniqueCatalog.courses.size)
        for (course in TechniqueCatalog.courses) {
            assertTrue(course.id in PatternFinder.supported, course.id)
            assertNotNull(patternKey(course.id), course.id)
        }
        assertEquals(PatternFinder.supported, TechniqueCatalog.entries.map { it.id }.filter { patternKey(it) != null }.toSet())
    }
}
