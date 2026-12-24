package domain.learn

import kotlinx.serialization.Serializable

/** Where a position comes from: a bundled puzzle and the moves that led from its givens to the position. */
@Serializable
data class ExerciseSource(val puzzleId: String, val attribution: String)

@Serializable
data class MarkData(val cell: Int, val digit: Int)

/** What the question names, so that only one answer is asked for: a house, or a digit. */
@Serializable
data class ExerciseScope(val house: HouseData? = null, val digit: Int? = null)

@Serializable
data class HouseData(val type: HouseType, val index: Int) {
    val house: House get() = House(type, index)
}

/** The part each cell plays in the pattern, as in [Pattern]. */
@Serializable
data class ExerciseRoles(val cells: List<Int>, val digits: List<Int>, val houses: List<HouseData> = emptyList(), val covers: List<HouseData> = emptyList())

/**
 * A lookalike on the same board that is not the pattern, for the lesson. [cells] and [digits] are what looks right,
 * with the cells or digits that spoil it. [house] is where it lies, if that matters.
 */
@Serializable
data class NearMiss(val cells: List<Int>, val digits: List<Int>, val house: HouseData? = null)

/**
 * One position to learn or practise on. It is complete: nothing is computed from the puzzle when it is shown.
 *
 * @property id stable, used for learning progress: technique ID, slash, number or "example"
 * @property candidates bit masks: digit 1 is 1, digit 2 is 2, digit 3 is 4 and so on. 0 for filled cells
 * @property accepted every complete answer that is right. Usually there is one
 * @property explanation key of the text, in the lesson files, that says why it works
 */
@Serializable
data class Exercise(
    val id: String,
    val technique: String,
    val source: ExerciseSource,
    val givens: String,
    val values: String,
    val candidates: List<Int>,
    val solution: String,
    val scope: ExerciseScope = ExerciseScope(),
    val roles: ExerciseRoles,
    val places: Boolean,
    val accepted: List<List<MarkData>>,
    val nearMiss: NearMiss? = null,
    val explanation: String
) {
    val isExample: Boolean get() = id.endsWith("/$EXAMPLE")
    val answers: List<Set<Mark>> get() = accepted.map { answer -> answer.map { Mark(it.cell, it.digit) }.toSet() }

    fun position() = Position(values.map { it.digitToInt() }, candidates.map(::digitsOf))

    /** The pattern this position was chosen for. */
    fun pattern(): Pattern {
        val marks = answers.first()
        return Pattern(technique, roles.cells, roles.digits, roles.houses.map { it.house }, roles.covers.map { it.house },
            if (places) marks else emptySet(), if (places) emptySet() else marks)
    }

    companion object {
        const val EXAMPLE = "example"
        fun digitsOf(mask: Int): Set<Int> = (1..9).filter { mask and (1 shl (it - 1)) != 0 }.toSet()
        fun maskOf(digits: Set<Int>): Int = digits.sumOf { 1 shl (it - 1) }
    }
}

@Serializable
data class ExerciseFile(val version: Int, val exercises: List<Exercise>)

/** The patterns of the exercise's technique that lie in what the question names. */
fun patternsInScope(exercise: Exercise, at: Position = exercise.position()): List<Pattern> =
    PatternFinder.find(exercise.technique, at).filter { pattern ->
        val house = exercise.scope.house?.house
        val digit = exercise.scope.digit
        // Naked cells may share two houses, of which the pattern names one
        (house == null || (if (exercise.technique.startsWith("naked-")) house.cells.containsAll(pattern.cells) else house in pattern.houses)) &&
            // Of the digits of a wing, the question names the one to remove. Fish and strong links have one digit
            (digit == null || pattern.digits.last() == digit)
    }

/** The name, in the text files, of the sentence that explains a pattern of this technique. Null if there is none. */
fun patternKey(technique: String): String? = when (technique) {
    "naked-single" -> "nakedSingle"
    "hidden-single" -> "hiddenSingle"
    "pointing", "claiming" -> technique
    "naked-pair", "naked-triple", "naked-quadruple" -> "nakedSubset"
    "hidden-pair", "hidden-triple", "hidden-quadruple" -> "hiddenSubset"
    "x-wing", "swordfish", "jellyfish" -> "fish"
    "xy-wing" -> "xyWing"
    "xyz-wing" -> "xyzWing"
    "skyscraper" -> "skyscraper"
    "two-string-kite" -> "kite"
    else -> null
}

/** The lookalikes of [pattern]'s technique on the board, each with exactly the flaw that the lesson describes. */
fun nearMisses(pattern: Pattern, at: Position): List<NearMiss> {
    val house = pattern.houses.firstOrNull()
    fun data(house: House) = HouseData(house.type, house.index)
    fun pairs(cells: List<Int>) = cells.flatMapIndexed { i, a -> cells.drop(i + 1).map { listOf(a, it) } }
    return when (pattern.technique) {
        // Two candidates left, not one
        "naked-single" -> (0..80).filter { at.values[it] == 0 && at.candidates[it].size == 2 }.map { NearMiss(listOf(it), at.candidates[it].sorted()) }
        // Two places left, not one
        "hidden-single" -> listOfNotNull(house).flatMap { h ->
            (1..9).map { it to at.places(h, it) }.filter { it.second.size == 2 }.map { (digit, cells) -> NearMiss(cells, listOf(digit), data(h)) }
        }
        // The places in the box are not in one line
        "pointing" -> House.boxes.flatMap { box ->
            (1..9).map { it to at.places(box, it) }.filter { (_, cells) -> cells.size in 2..3 && (House.rows + House.columns).none { it.cells.containsAll(cells) } }
                .map { (digit, cells) -> NearMiss(cells, listOf(digit), data(box)) }
        }
        // The places in the line are in more than one box
        "claiming" -> (House.rows + House.columns).flatMap { line ->
            (1..9).map { it to at.places(line, it) }.filter { (_, cells) -> cells.size in 2..3 && House.boxes.none { it.cells.containsAll(cells) } }
                .map { (digit, cells) -> NearMiss(cells, listOf(digit), data(line)) }
        }
        // One cell has a third candidate
        "naked-pair" -> House.all.flatMap { h ->
            pairs(at.open(h)).filter { cells -> cells.map { at.candidates[it].size }.sorted() == listOf(2, 3) && cells.flatMap { at.candidates[it] }.toSet().size == 3 }
                .map { cells -> NearMiss(cells.sortedBy { at.candidates[it].size }, cells.flatMap { at.candidates[it] }.distinct().sorted(), data(h)) }
        }
        // Three cells, but four digits between them. Or four cells and five digits
        "naked-triple", "naked-quadruple" -> { val size = pattern.cells.size; House.all.flatMap { h ->
            at.open(h).filter { at.candidates[it].size in 2..size }.combinations(size)
                .map { cells -> cells to cells.flatMap { at.candidates[it] }.distinct().sorted() }.filter { it.second.size == size + 1 }
                .map { (cells, digits) -> NearMiss(cells, digits, data(h)) }
        } }
        // Two digits share two cells, but one of them has a third place. That cell comes last
        "hidden-pair" -> House.all.flatMap { h ->
            (1..9).flatMap { a -> (1..9).filter { it != a }.map { a to it } }.mapNotNull { (a, b) ->
                val (first, second) = at.places(h, a) to at.places(h, b)
                if (first.size == 2 && second.size == 3 && second.containsAll(first)) NearMiss(first + (second - first.toSet()), listOf(a, b), data(h)) else null
            }
        }
        // As many digits as cells, but for one digit that has one more place. That cell comes last
        "hidden-triple", "hidden-quadruple" -> { val size = pattern.digits.size; House.all.flatMap { h ->
            (1..9).filter { at.places(h, it).size in 2..size + 1 }.combinations(size).flatMap { digits ->
                val cells = digits.flatMap { at.places(h, it) }.distinct().sorted()
                if (cells.size != size + 1) emptyList() else cells.filter { cell -> digits.count { at.has(cell, it) } == 1 }
                    .map { extra -> NearMiss(cells - extra + extra, digits, data(h)) }
            }
        } }
        // Three lines share three crossing lines, but for one place outside them. That cell comes last
        "swordfish" -> listOf(House.rows to House.columns, House.columns to House.rows).flatMap { (bases, covers) ->
            (1..9).flatMap { digit -> bases.filter { at.places(it, digit).size in 2..4 }.combinations(3).flatMap { lines ->
                val cells = lines.flatMap { at.places(it, digit) }.sorted()
                val cover = covers.filter { line -> cells.any { it in line.cells } }
                if (cover.size != 4) emptyList() else cover.mapNotNull { line -> cells.filter { it in line.cells }.singleOrNull() }
                    .map { extra -> NearMiss(cells - extra + extra, listOf(digit), data(lines.first { extra in it.cells })) }
            } }
        }
        // A cell that sees one free end only
        "skyscraper", "two-string-kite" -> {
            val digit = pattern.digits.single()
            val (a, b) = pattern.links.map { it.free }
            (0..80).filter { it !in pattern.cells && at.has(it, digit) && sees(it, a) != sees(it, b) }.map { NearMiss(listOf(it), listOf(digit)) }
        }
        // Two lines share two crossing lines, but one has a third place. That cell comes last
        "x-wing" -> listOf(House.rows to House.columns, House.columns to House.rows).flatMap { (bases, covers) ->
            (1..9).flatMap { digit -> bases.flatMap { a -> bases.filter { it != a }.mapNotNull { b ->
                val (first, second) = at.places(a, digit) to at.places(b, digit)
                val cover = covers.filter { line -> first.any { it in line.cells } }
                val shared = second.filter { cell -> cover.any { cell in it.cells } }
                if (first.size == 2 && cover.size == 2 && second.size == 3 && shared.size == 2) NearMiss(first + shared + (second - shared.toSet()), listOf(digit), data(b)) else null
            } } }
        }
        // A cell that sees one pincer only, or for an XYZ-Wing both pincers but not the hinge
        "xy-wing", "xyz-wing" -> {
            val z = pattern.digits.last()
            val (hinge, a, b) = pattern.cells
            (0..80).filter { cell -> cell !in pattern.cells && at.has(cell, z) &&
                if (pattern.technique == "xy-wing") sees(cell, a) != sees(cell, b) else sees(cell, a) && sees(cell, b) && !sees(cell, hinge) }
                .map { NearMiss(listOf(it), listOf(z)) }
        }
        else -> emptyList()
    }
}

/** Everything that is wrong with [exercise], judged by the rules alone. Empty for a sound one. */
fun problemsOf(exercise: Exercise): List<String> = buildList {
    val at = exercise.position()
    val digits = '1'..'9'
    if (exercise.givens.length != 81 || exercise.values.length != 81 || exercise.solution.length != 81) add("not 81 cells")
    if (exercise.solution.any { it !in digits } || House.all.any { house -> house.cells.map { exercise.solution[it] }.toSet().size != 9 }) add("the solution breaks the rules")
    for (cell in 0..80) {
        val name = "cell $cell"
        val value = at.values[cell]
        val right = exercise.solution[cell].digitToInt()
        if (exercise.givens[cell] in digits && exercise.givens[cell] != exercise.values[cell]) add("$name: a given is missing")
        if (value != 0 && value != right) add("$name: wrong value")
        if (value != 0 && at.candidates[cell].isNotEmpty()) add("$name: candidates in a filled cell")
        if (value == 0 && right !in at.candidates[cell]) add("$name: the solution is not among the candidates")
        if (value == 0 && !at.allowed(cell).containsAll(at.candidates[cell])) add("$name: a candidate breaks the rules")
    }
    val pattern = exercise.pattern()
    val found = patternsInScope(exercise, at)
    if (found.none { it.cells == pattern.cells && it.digits == pattern.digits && it.houses == pattern.houses && it.covers == pattern.covers && it.effects == pattern.effects })
        add("the pattern is not there as described")
    if (found.map { it.effects }.toSet() != exercise.answers.toSet()) add("accepted answers differ from the patterns: ${found.map { it.effects }}")
    if (exercise.answers.size != exercise.answers.toSet().size || exercise.answers.any { it.isEmpty() }) add("empty or repeated answers")
    if (exercise.explanation != patternKey(exercise.technique)) add("the explanation is for another pattern")
    if (exercise.isExample != (exercise.nearMiss != null)) add("examples, and only they, need a lookalike")
    exercise.nearMiss?.let { if (it !in nearMisses(pattern, at)) add("the lookalike does not have the flaw that the lesson describes") }
    for (mark in exercise.answers.flatten()) {
        if (!at.has(mark.cell, mark.digit)) add("$mark is not a candidate")
        val right = exercise.solution[mark.cell].digitToInt() == mark.digit
        if (right != exercise.places) add(if (exercise.places) "$mark places a wrong digit" else "$mark removes the solution")
    }
}
