package domain.review

import domain.learn.*

/**
 * Checks what [PatternFinder] found by another road: each removal is tried out, and must leave something without a
 * place. Nothing here knows the solution of the puzzle.
 *
 * Returns the cells that show why [pattern] is right, or null if it is not proven. For singles these are filled cells
 * that rule out the alternatives; for all others the pattern itself. The candidates of [at] must be those of the
 * rules: a pattern that rests on a note somebody crossed out is not proven.
 */
fun evidenceFor(pattern: Pattern, at: Position): Set<Int>? {
    if (pattern.effects.isEmpty() || pattern.effects.any { !at.has(it.cell, it.digit) }) return null
    if ((0..80).any { at.candidates[it] != at.allowed(it) }) return null
    if (pattern.placements.isNotEmpty()) return singleEvidence(pattern, at)
    return pattern.cells.toSet().takeIf { cells ->
        cells.all { at.values[it] == 0 } && pattern.eliminations.all { Trial(it, at).fails(pattern) }
    }
}

private fun singleEvidence(pattern: Pattern, at: Position): Set<Int>? {
    val (cell, digit) = pattern.placements.singleOrNull() ?: return null
    if (pattern.eliminations.isNotEmpty() || pattern.cells != listOf(cell)) return null
    fun holder(target: Int, value: Int) = House.of(target).flatMap { it.cells }.filter { at.values[it] == value }.minOrNull()
    return when (pattern.technique) {
        "naked-single" -> ((1..9) - digit).map { holder(cell, it) ?: return null }.toSet()
        "hidden-single" -> {
            val house = pattern.houses.singleOrNull()?.takeIf { cell in it.cells && it.cells.none { other -> at.values[other] == digit } } ?: return null
            (at.open(house) - cell).map { holder(it, digit) ?: return null }.toSet()
        }
        else -> null
    }
}

/** The board if [mark] were placed: only what follows at once in the cells and houses of a pattern. */
private class Trial(private val mark: Mark, private val at: Position) {
    private fun candidates(cell: Int): Set<Int> = when {
        cell == mark.cell -> setOf(mark.digit)
        sees(cell, mark.cell) -> at.allowed(cell) - mark.digit
        else -> at.allowed(cell)
    }
    private fun places(house: House, digit: Int) = house.cells.filter { at.values[it] == 0 && digit in candidates(it) }

    fun fails(pattern: Pattern): Boolean {
        val cells = pattern.cells
        val base = pattern.houses
        return when (pattern.technique) {
            "pointing", "claiming" -> places(base.single(), pattern.digits.single()).isEmpty()
            // More cells than digits left for them
            "naked-pair", "naked-triple", "naked-quadruple" -> mark.cell !in cells && base.single().cells.containsAll(cells) &&
                cells.flatMap(::candidates).toSet().size < cells.size
            // More digits than places left for them
            "hidden-pair", "hidden-triple", "hidden-quadruple" -> mark.digit !in pattern.digits &&
                pattern.digits.flatMap { places(base.single(), it) }.toSet().size < pattern.digits.size
            "x-wing", "swordfish" -> {
                val rows = base.all { it.type == HouseType.ROW }
                if (!rows && base.any { it.type != HouseType.COLUMN }) return false
                // More lines than crossing lines left for them
                base.flatMap { places(it, pattern.digits.single()) }.map { if (rows) it % 9 else it / 9 }.toSet().size < base.size
            }
            // Each link is left with its joined end at most, and those see each other
            "skyscraper", "two-string-kite" -> pattern.links.let { (a, b) ->
                sees(a.joined, b.joined) && listOf(a, b).all { link -> places(link.house, pattern.digits.single()).all { it == link.joined } }
            }
            // Both pincers are decided, and leave nothing for the hinge
            "xy-wing", "xyz-wing" -> {
                val (hinge, a, b) = cells
                val (x, y) = candidates(a) to candidates(b)
                x.size == 1 && y.size == 1 && sees(hinge, a) && sees(hinge, b) && (candidates(hinge) - x - y).isEmpty()
            }
            else -> false
        }
    }
}
