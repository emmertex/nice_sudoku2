package domain.review

import domain.learn.*
import kotlin.test.*

/**
 * Small boards worked out by hand, one for each family. Beside each stands a near miss: the same board but for one
 * cell, where the pattern is gone. All candidates come from the filled cells alone.
 */
class EvidenceTest {
    private fun cell(name: String) = (name[1].digitToInt() - 1) * 9 + name[3].digitToInt() - 1
    private fun cells(vararg names: String) = names.map(::cell).toSet()
    /** Rows of nine from the first one on, with . for an open cell. */
    private fun rows(vararg rows: Pair<Int, String>, more: Map<String, Int> = emptyMap()): Position {
        val values = CharArray(81) { '0' }
        for ((row, text) in rows) text.forEachIndexed { column, c -> if (c != '.') values[(row - 1) * 9 + column] = c }
        for ((name, digit) in more) values[cell(name)] = digit.digitToChar()
        return Position.of(values.concatToString())
    }
    private fun without(at: Position, name: String) = Position.of(at.values.toMutableList().also { check(it[cell(name)] != 0); it[cell(name)] = 0 }.joinToString(""))

    /** [at] has the pattern with these effects and it is proven. Without the digit in [spoiler] there is no such pattern, and the old one is refused. */
    private fun check(technique: String, at: Position, effects: Set<Mark>, spoiler: String): Set<Int> {
        val pattern = assertNotNull(PatternFinder.find(technique, at).find { it.effects == effects }, "$technique in ${PatternFinder.find(technique, at)}")
        val evidence = assertNotNull(evidenceFor(pattern, at), technique)
        val miss = without(at, spoiler)
        assertTrue(PatternFinder.find(technique, miss).none { it.cells == pattern.cells && it.digits == pattern.digits }, "$technique without $spoiler")
        assertNull(evidenceFor(pattern, miss), "$technique is not proven without $spoiler")
        // Neither with one effect too many, nor with none
        val more = (0..80).firstNotNullOf { c -> (1..9).map { Mark(c, it) }.find { at.has(c, it.digit) && it !in effects && c !in pattern.cells && c / 9 !in pattern.cells.map { p -> p / 9 } && c % 9 !in pattern.cells.map { p -> p % 9 } && pattern.cells.none { p -> sees(c, p) } } }
        assertNull(evidenceFor(pattern.copy(eliminations = pattern.eliminations + more), at), "$technique with $more")
        assertNull(evidenceFor(pattern.copy(eliminations = emptySet(), placements = emptySet()), at))
        return evidence
    }
    private fun marks(digit: Int, vararg names: String) = names.map { Mark(cell(it), digit) }.toSet()

    @Test fun hiddenSingle() {
        // Row 2, row 3, column 2 and column 3 each have a 5: box 1 has room for it in R1C1 only
        val at = rows(more = mapOf("R2C5" to 5, "R3C8" to 5, "R5C2" to 5, "R8C3" to 5))
        assertEquals(cells("R2C5", "R3C8", "R5C2", "R8C3"), check("hidden-single", at, marks(5, "R1C1"), spoiler = "R8C3"))
    }

    @Test fun nakedSingle() {
        // R5C5 sees 1 2 3 in its row, 4 5 6 in its column and 7 8 in its box
        val at = rows(more = mapOf("R5C1" to 1, "R5C2" to 2, "R5C9" to 3, "R1C5" to 4, "R2C5" to 5, "R9C5" to 6, "R4C4" to 7, "R6C6" to 8))
        assertEquals(8, check("naked-single", at, marks(9, "R5C5"), spoiler = "R6C6").size)
    }

    @Test fun lockedCandidates() {
        // Box 1 is full but for its top row
        val pointing = rows(2 to "123......", 3 to "467......")
        check("pointing", pointing, marks(5, "R1C4", "R1C5", "R1C6", "R1C7", "R1C8", "R1C9"), spoiler = "R3C3")
        // Row 1 is full but for box 1
        val claiming = rows(1 to "...123467")
        check("claiming", claiming, marks(5, "R2C1", "R2C2", "R2C3", "R3C1", "R3C2", "R3C3"), spoiler = "R1C9")
    }

    @Test fun subsets() {
        // Row 1 lacks 7 8 9, and the first two columns have their 7: 8 and 9 for R1C1 and R1C2
        val naked = rows(1 to "...123456", more = mapOf("R5C1" to 7, "R8C2" to 7))
        val rest = listOf("R1C3", "R2C1", "R2C2", "R2C3", "R3C1", "R3C2", "R3C3")
        check("naked-pair", naked, rest.flatMap { listOf(Mark(cell(it), 8), Mark(cell(it), 9)) }.toSet(), spoiler = "R8C2")
        // Boxes 2 and 3 and column 3 have their 1 and 2: only R1C1 and R1C2 are left for both in row 1
        val hidden = rows(more = mapOf("R2C5" to 1, "R3C5" to 2, "R3C8" to 1, "R2C8" to 2, "R5C3" to 1, "R8C3" to 2))
        check("hidden-pair", hidden, (3..9).flatMap { listOf(Mark(cell("R1C1"), it), Mark(cell("R1C2"), it)) }.toSet(), spoiler = "R8C3")
    }

    @Test fun fish() {
        // Rows 2 and 6 both lack 4 and 9, in columns 3 and 7
        val at = rows(2 to "12.356.78", 6 to "35.612.87")
        val both = listOf(1, 3, 4, 5, 7, 8, 9).flatMap { listOf("R${it}C3", "R${it}C7") }.toTypedArray()
        check("x-wing", at, marks(4, *both), spoiler = "R2C9")
    }

    @Test fun links() {
        // The 4 of row 1 is in C2 or C7, the 4 of row 5 in C2 or C9
        val skyscraper = rows(1 to "1.2356.78", 5 to "2.153768.")
        check("skyscraper", skyscraper, marks(4, "R2C9", "R3C9", "R4C7", "R6C7"), spoiler = "R5C8")
        // The 4 of row 1 is in C2 or C7, the 4 of column 1 in R2 or R7. R1C2 and R2C1 share box 1
        val kite = rows(1 to "1.2356.78", more = mapOf("R3C1" to 3, "R4C1" to 5, "R5C1" to 6, "R6C1" to 7, "R8C1" to 8, "R9C1" to 2))
        check("two-string-kite", kite, marks(4, "R7C7"), spoiler = "R4C1")
    }

    @Test fun wings() {
        // R5C5 {1,2}, R5C9 {1,3}, R1C5 {2,3}: whichever R5C5 is, R1C9 sees a 3
        val xy = rows(1 to "1456.789.", 5 to "4567.89..", more = mapOf("R4C4" to 3, "R4C8" to 2))
        check("xy-wing", xy, marks(3, "R1C9"), spoiler = "R4C8")
        // The hinge R5C5 can be 3 as well, so the target R5C6 sees all three cells
        val xyz = rows(4 to "1.....456", 5 to "4567..98.", more = mapOf("R3C9" to 2, "R1C4" to 9, "R2C4" to 8))
        check("xyz-wing", xyz, marks(3, "R5C6"), spoiler = "R3C9")
    }

    @Test fun aPatternThatRestsOnNotesIsNotProven() {
        // The player crossed out everything but 3 and 8 in two cells. That may be right, but nothing on the board says so
        val bare = Position.of("0".repeat(81))
        val noted = Position(bare.values, bare.candidates.mapIndexed { cell, all -> if (cell == 0 || cell == 1) setOf(3, 8) else all })
        val pair = PatternFinder.find("naked-pair", noted).first()
        assertNull(evidenceFor(pair, noted))
        assertNull(evidenceFor(pair, bare))
    }

    @Test fun techniquesWithoutAProofAreRefused() {
        val at = rows(2 to "12.356.78", 6 to "35.612.87")
        val wing = PatternFinder.find("x-wing", at).first()
        assertNull(evidenceFor(wing.copy(technique = "jellyfish"), at))
    }
}
