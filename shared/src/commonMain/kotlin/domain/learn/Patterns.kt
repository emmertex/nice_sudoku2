package domain.learn

/** A digit in a cell, either to be placed or to be removed. Cells are 0-80, digits 1-9. */
data class Mark(val cell: Int, val digit: Int)

enum class HouseType { ROW, COLUMN, BOX }

/** A row, column or box. [index] is 0-8. */
data class House(val type: HouseType, val index: Int) {
    val cells: List<Int> = (0..8).map {
        when (type) {
            HouseType.ROW -> index * 9 + it
            HouseType.COLUMN -> it * 9 + index
            HouseType.BOX -> (index / 3 * 3 + it / 3) * 9 + index % 3 * 3 + it % 3
        }
    }

    companion object {
        val rows = (0..8).map { House(HouseType.ROW, it) }
        val columns = (0..8).map { House(HouseType.COLUMN, it) }
        val boxes = (0..8).map { House(HouseType.BOX, it) }
        val all = rows + columns + boxes

        /** The three houses of [cell]: row, column, box. */
        fun of(cell: Int): List<House> = listOf(rows[cell / 9], columns[cell % 9], boxes[cell / 27 * 3 + cell % 9 / 3])
    }
}

/** Whether two cells share a house. A cell does not see itself. */
fun sees(a: Int, b: Int): Boolean = a != b && House.of(a).any { it in House.of(b) }

/**
 * The board as the rules see it: for each cell the digits it can still take, or the digit it holds.
 * Pencil marks removed earlier are missing here, so a pattern is judged by what is really on the board.
 */
class Position(val values: List<Int>, val candidates: List<Set<Int>>) {
    init { require(values.size == 81 && candidates.size == 81) }

    fun has(cell: Int, digit: Int): Boolean = values[cell] == 0 && digit in candidates[cell]
    fun open(house: House): List<Int> = house.cells.filter { values[it] == 0 }
    fun places(house: House, digit: Int): List<Int> = house.cells.filter { has(it, digit) }

    /** Digits that the rules alone allow in [cell], whatever has been crossed out. */
    fun allowed(cell: Int): Set<Int> =
        if (values[cell] != 0) emptySet() else (1..9).toSet() - House.of(cell).flatMap { it.cells }.map { values[it] }.toSet()

    fun after(pattern: Pattern): Position {
        val newValues = values.toMutableList()
        val marks = candidates.map { it.toMutableSet() }
        for ((cell, digit) in pattern.placements) {
            newValues[cell] = digit
            marks[cell].clear()
            for (house in House.of(cell)) for (peer in house.cells) marks[peer].remove(digit)
        }
        for ((cell, digit) in pattern.eliminations) marks[cell].remove(digit)
        return Position(newValues, marks)
    }

    companion object {
        fun of(values: String): Position {
            val digits = values.map { it.digitToIntOrNull() ?: 0 }
            val bare = Position(digits, List(81) { emptySet() })
            return Position(digits, (0..80).map { bare.allowed(it) })
        }
    }
}

/**
 * One pattern found on a board, with the part each cell plays in it.
 *
 * @property cells the cells that form the pattern. For wings the hinge comes first. For two strong links: joined end
 *   and free end of the first link, then of the second
 * @property digits the digits of the pattern. For wings the shared digit comes last
 * @property houses where the pattern lies: the house that shows it, the base lines of a fish, or the lines of the links
 * @property covers houses that lose the digit: the crossing line or box, or the cover lines of a fish. For two strong
 *   links it is the house that joins them, which loses nothing
 */
data class Pattern(
    val technique: String,
    val cells: List<Int>,
    val digits: List<Int>,
    val houses: List<House> = emptyList(),
    val covers: List<House> = emptyList(),
    val placements: Set<Mark> = emptySet(),
    val eliminations: Set<Mark> = emptySet()
) {
    val effects: Set<Mark> get() = placements + eliminations

    /** The strong links of a Skyscraper or Two-String Kite. Empty for all other patterns. */
    val links: List<StrongLink> get() =
        if (technique !in LINKED) emptyList() else cells.chunked(2).mapIndexed { i, (joined, free) -> StrongLink(houses[i], joined, free) }

    companion object {
        /** Techniques made of two strong links for one digit, joined at one end each. */
        val LINKED = setOf("skyscraper", "two-string-kite")
    }
}

/** The only two places for a digit in [house]: one of them holds it. [joined] shares a house with the other link, [free] does not. */
data class StrongLink(val house: House, val joined: Int, val free: Int)

/**
 * Finds patterns by their definitions alone, without the solver. Exercises are validated and answers are judged with
 * this, and hints use it to confirm the cells of a pattern before naming them. Only patterns that change something
 * are reported.
 */
object PatternFinder {
    private val exact = Finder(loose = false)
    private val loose = Finder(loose = true)

    /** The techniques this can confirm, by stable ID. */
    val supported: Set<String> get() = Finder.supported

    fun find(technique: String, at: Position): List<Pattern> = exact.find(technique, at)

    /**
     * Everything on the board that a player could fairly call by the name of [technique], even if it changes nothing or
     * is a borderline case that [find] leaves out. Used to be sure that an answer is wrong, never to justify a move.
     */
    fun present(technique: String, at: Position): List<Pattern> = loose.find(technique, at)
}

private class Finder(private val loose: Boolean) {
    companion object {
        private val subsetSizes = mapOf("pair" to 2, "triple" to 3, "quadruple" to 4)
        private val fishSizes = mapOf("x-wing" to 2, "swordfish" to 3, "jellyfish" to 4)

        val supported: Set<String> = setOf("naked-single", "hidden-single", "pointing", "claiming", "xy-wing", "xyz-wing") +
            subsetSizes.keys.flatMap { listOf("naked-$it", "hidden-$it") } + fishSizes.keys + Pattern.LINKED
    }

    /** The fewest candidates or places that a part of a subset or fish may have. */
    private val least = if (loose) 1 else 2
    private fun changesNothing(removed: Set<Mark>) = !loose && removed.isEmpty()

    fun find(technique: String, at: Position): List<Pattern> = when (technique) {
        "naked-single" -> nakedSingles(at)
        "hidden-single" -> hiddenSingles(at)
        "pointing" -> pointing(at)
        "claiming" -> claiming(at)
        "xy-wing" -> xyWings(at)
        "xyz-wing" -> xyzWings(at)
        "skyscraper" -> skyscrapers(at)
        "two-string-kite" -> kites(at)
        in fishSizes -> fish(technique, fishSizes.getValue(technique), at)
        else -> {
            val size = subsetSizes[technique.substringAfter('-')]
            when {
                size == null -> emptyList()
                technique.startsWith("naked-") -> nakedSubsets(technique, size, at)
                technique.startsWith("hidden-") -> hiddenSubsets(technique, size, at)
                else -> emptyList()
            }
        }
    }

    private fun nakedSingles(at: Position) = (0..80).filter { at.values[it] == 0 && at.candidates[it].size == 1 }.map { cell ->
        val digit = at.candidates[cell].single()
        Pattern("naked-single", listOf(cell), listOf(digit), placements = setOf(Mark(cell, digit)))
    }

    /** Only cells with other candidates as well: without any, it is a naked single. */
    private fun hiddenSingles(at: Position) = House.all.flatMap { house ->
        (1..9).mapNotNull { digit ->
            val cell = at.places(house, digit).singleOrNull()?.takeIf { loose || at.candidates[it].size > 1 } ?: return@mapNotNull null
            Pattern("hidden-single", listOf(cell), listOf(digit), listOf(house), placements = setOf(Mark(cell, digit)))
        }
    }

    /** From a box: all places for a digit in one line, so the rest of the line loses it. */
    private fun pointing(at: Position) = House.boxes.flatMap { box -> (House.rows + House.columns).flatMap { line -> locked("pointing", box, line, at) } }

    /** From a line: all places for a digit in one box, so the rest of the box loses it. */
    private fun claiming(at: Position) = (House.rows + House.columns).flatMap { line -> House.boxes.flatMap { box -> locked("claiming", line, box, at) } }

    private fun locked(technique: String, from: House, to: House, at: Position): List<Pattern> {
        if (from.cells.none { it in to.cells }) return emptyList()
        return (1..9).mapNotNull { digit ->
            val cells = at.places(from, digit)
            if (cells.size < 2 || !to.cells.containsAll(cells)) return@mapNotNull null
            val removed = (at.places(to, digit) - cells.toSet()).map { Mark(it, digit) }.toSet()
            if (changesNothing(removed)) null else Pattern(technique, cells, listOf(digit), listOf(from), listOf(to), eliminations = removed)
        }
    }

    /** One pattern for each set of cells, also if they share two houses: both lose the digits. */
    private fun nakedSubsets(technique: String, size: Int, at: Position) = House.all.flatMap { house ->
        at.open(house).filter { at.candidates[it].size in least..size }.combinations(size).mapNotNull { cells ->
            val digits = cells.flatMap { at.candidates[it] }.distinct().sorted()
            if (digits.size != size) return@mapNotNull null
            val shared = House.all.filter { it.cells.containsAll(cells) }
            val removed = (shared.flatMap { at.open(it) }.distinct() - cells.toSet())
                .flatMap { cell -> digits.filter { at.has(cell, it) }.map { Mark(cell, it) } }.toSet()
            if (changesNothing(removed)) null else Pattern(technique, cells, digits, listOf(house), eliminations = removed)
        }
    }.distinctBy { it.cells }

    private fun hiddenSubsets(technique: String, size: Int, at: Position) = House.all.flatMap { house ->
        (1..9).filter { at.places(house, it).size in least..size }.combinations(size).mapNotNull { digits ->
            val cells = digits.flatMap { at.places(house, it) }.distinct().sorted()
            if (cells.size != size) return@mapNotNull null
            val removed = cells.flatMap { cell -> (at.candidates[cell] - digits.toSet()).map { Mark(cell, it) } }.toSet()
            if (changesNothing(removed)) null else Pattern(technique, cells, digits, listOf(house), eliminations = removed)
        }
    }

    private fun fish(technique: String, size: Int, at: Position): List<Pattern> =
        listOf(House.rows to House.columns, House.columns to House.rows).flatMap { (bases, covers) ->
            (1..9).flatMap { digit ->
                bases.filter { at.places(it, digit).size in least..size }.combinations(size).mapNotNull { base ->
                    val cells = base.flatMap { at.places(it, digit) }.sorted()
                    val cover = covers.filter { line -> cells.any { it in line.cells } }
                    if (cover.size != size) return@mapNotNull null
                    val removed = (cover.flatMap { at.places(it, digit) } - cells.toSet()).map { Mark(it, digit) }.toSet()
                    if (changesNothing(removed)) null else Pattern(technique, cells, listOf(digit), base, cover, eliminations = removed)
                }
            }
        }

    /** The two places for a digit in a line, both ways round, with the house that shows them. */
    private fun strongLinks(lines: List<House>, digit: Int, at: Position): List<StrongLink> = lines.flatMap { line ->
        at.places(line, digit).takeIf { it.size == 2 }?.let { (a, b) -> listOf(StrongLink(line, a, b), StrongLink(line, b, a)) }.orEmpty()
    }

    /**
     * Two parallel strong links with one end each in the same crossing line. The joined ends cannot both hold the digit,
     * so at least one free end does. If the free ends are aligned too, it is an X-Wing.
     */
    private fun skyscrapers(at: Position): List<Pattern> = listOf(House.rows to House.columns, House.columns to House.rows).flatMap { (lines, crossing) ->
        (1..9).flatMap { digit -> strongLinks(lines, digit, at).combinations(2).mapNotNull { (a, b) ->
            if (a.house == b.house) return@mapNotNull null
            val joint = crossing.find { a.joined in it.cells && b.joined in it.cells } ?: return@mapNotNull null
            if (crossing.any { a.free in it.cells && b.free in it.cells }) null else linked("skyscraper", digit, a, b, joint, at)
        } }
    }

    /** A strong link in a row and one in a column, with one end each in the same box: two different cells. The free ends lie outside. */
    private fun kites(at: Position): List<Pattern> = (1..9).flatMap { digit ->
        val columns = strongLinks(House.columns, digit, at)
        strongLinks(House.rows, digit, at).flatMap { a -> columns.mapNotNull { b ->
            val joint = House.boxes.find { a.joined in it.cells && b.joined in it.cells } ?: return@mapNotNull null
            if (a.joined == b.joined || a.free in joint.cells || b.free in joint.cells) null else linked("two-string-kite", digit, a, b, joint, at)
        } }
    }

    /** What sees both free ends loses the digit. Where that would be a joined end, a shorter argument applies and not this one. */
    private fun linked(technique: String, digit: Int, a: StrongLink, b: StrongLink, joint: House, at: Position): Pattern? {
        val cells = listOf(a.joined, a.free, b.joined, b.free)
        val removed = (0..80).filter { cell -> at.has(cell, digit) && sees(cell, a.free) && sees(cell, b.free) }.map { Mark(it, digit) }.toSet()
        if (changesNothing(removed) || !loose && removed.any { it.cell in cells }) return null
        return Pattern(technique, cells, listOf(digit), listOf(a.house, b.house), listOf(joint), eliminations = removed)
    }

    /** Hinge {X,Y} with pincers {X,Z} and {Y,Z}. A target must see both pincers. */
    private fun xyWings(at: Position): List<Pattern> {
        val pairs = (0..80).filter { at.values[it] == 0 && at.candidates[it].size == 2 }
        return pairs.flatMap { hinge -> pairs.filter { sees(hinge, it) }.combinations(2).mapNotNull { pincers ->
            wing("xy-wing", hinge, pincers, at) { z -> z !in at.candidates[hinge] }
        } }
    }

    /** Hinge {X,Y,Z} with pincers {X,Z} and {Y,Z}. The hinge can be Z too, so a target must see all three cells. */
    private fun xyzWings(at: Position): List<Pattern> {
        val hinges = (0..80).filter { at.values[it] == 0 && at.candidates[it].size == 3 }
        return hinges.flatMap { hinge ->
            (0..80).filter { sees(hinge, it) && at.values[it] == 0 && at.candidates[it].size == 2 && at.candidates[hinge].containsAll(at.candidates[it]) }
                .combinations(2).mapNotNull { pincers -> wing("xyz-wing", hinge, pincers, at) { z -> z in at.candidates[hinge] } }
        }
    }

    private fun wing(technique: String, hinge: Int, pincers: List<Int>, at: Position, fits: (Int) -> Boolean): Pattern? {
        val (a, b) = pincers.map { at.candidates[it] }
        val z = (a intersect b).singleOrNull()?.takeIf(fits) ?: return null
        if ((a union b) - z != at.candidates[hinge] - z) return null
        val seen = if (z in at.candidates[hinge]) pincers + hinge else pincers
        val removed = (0..80).filter { cell -> cell != hinge && at.has(cell, z) && seen.all { sees(cell, it) } }.map { Mark(it, z) }.toSet()
        if (changesNothing(removed)) return null
        return Pattern(technique, listOf(hinge) + pincers, ((a union b) - z).sorted() + z, eliminations = removed)
    }
}

internal fun <T> List<T>.combinations(size: Int): List<List<T>> = when {
    size == 0 -> listOf(emptyList())
    size > this.size -> emptyList()
    else -> drop(1).combinations(size - 1).map { listOf(first()) + it } + drop(1).combinations(size)
}
