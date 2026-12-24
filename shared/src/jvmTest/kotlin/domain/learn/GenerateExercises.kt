package domain.learn

import domain.SolutionFinder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.util.stream.Collectors

/** Practice positions for each technique, besides the worked example. */
private const val PRACTICE = 6

/**
 * Positions that ExerciseSolverTest turned down. In this one StormDoku confirms the removals, but only as "Locked
 * Triples", its name for naked and hidden ones alike.
 */
private val REJECTED = setOf("hidden-triple" to "tough_88")

private class Puzzle(val id: String, val givens: String, val solution: String, val author: String)

/** A pattern on a board that would make a good question. Lower [cost] is better. */
private class Found(val puzzle: Puzzle, val at: Position, val pattern: Pattern, val scope: ExerciseScope, val misses: List<NearMiss>, val cost: Double)

/**
 * Finds more practice positions for the Learn screen in the bundled puzzles. Published positions are only read: they
 * keep their IDs, and what is missing goes to a file of its own.
 *
 * Every puzzle is played from its givens, one pattern at a time and the simplest first, as a player with complete
 * pencil marks would. On the way, patterns are collected that are the only one of their kind in a named house, or for
 * a named digit. The puzzles themselves are only read.
 *
 * Arguments: the web resources, the output file, and how many of the published files to build on (all if missing).
 */
fun main(args: Array<String>) {
    val resources = File(args[0])
    val files = exerciseFiles(resources)
    val base = args.getOrNull(2)?.toInt() ?: files.size
    val published = files.take(base).flatMap { Json.decodeFromString<ExerciseFile>(it.readText()).exercises }
    val output = File(args.getOrNull(1) ?: "$resources/learn/exercises-${base + 1}.json")
    check(!output.exists()) { "$output exists. Published positions are never replaced: choose another output file, or see DEVELOPMENT.md" }
    val missing = TechniqueCatalog.courses.associate { course ->
        course.id to (listOf(Exercise.EXAMPLE) + (1..PRACTICE).map { "$it" }).filter { number -> published.none { it.id == "${course.id}/$number" } }
    }.filterValues { it.isNotEmpty() }
    if (missing.isEmpty()) return println("Every technique has an example and $PRACTICE positions. Nothing written.")

    val puzzles = listOf("beginner", "easy", "medium", "tough", "hard", "expert", "diabolical").flatMap { category ->
        Json.parseToJsonElement(File(resources, "puzzles/$category.json").readText()).jsonObject.getValue("puzzles").jsonArray.map { it.jsonObject }.map {
            fun text(key: String) = it.getValue(key).jsonPrimitive.content
            Puzzle("${category}_${text("puzzleId")}", text("givens").replace('.', '0'), text("solution"), text("author"))
        }
    }
    val found = puzzles.parallelStream().map(::play).collect(Collectors.toList()).flatten().groupBy { it.pattern.technique }
    println("Possible positions: ${missing.keys.associateWith { id -> found[id].orEmpty().let { all -> "${all.size} in ${all.distinctBy { it.puzzle.id }.size} puzzles" } }}")
    val used = published.map { it.source.puzzleId }.toMutableSet()
    // The rarest patterns choose their puzzles first
    val chosen = missing.keys.sortedBy { id -> found[id].orEmpty().distinctBy { it.puzzle.id }.size }
        .associateWith { id -> choose(found[id].orEmpty(), missing.getValue(id), published.filter { it.technique == id }.map { it.pattern() }, used) }
    val exercises = missing.flatMap { (id, numbers) -> chosen.getValue(id).zip(numbers) { it, number -> exercise(it, "$id/$number", number == Exercise.EXAMPLE) } }
    for (exercise in exercises) {
        check(problemsOf(exercise).isEmpty()) { "${exercise.id}: ${problemsOf(exercise)}" }
        check(SolutionFinder.uniqueSolution(exercise.givens) == exercise.solution) { exercise.id }
        println("${exercise.id} ${exercise.source.puzzleId} ${exercise.scope} ${exercise.roles.houses.map { "${it.type}${it.index + 1}" }} ${exercise.roles.cells} ${exercise.roles.digits} removes=${exercise.accepted.first().size} open=${exercise.values.count { it == '0' }}")
    }
    output.absoluteFile.parentFile.mkdirs()
    // One line for each position keeps later changes readable
    output.writeText("{\"version\":${base + 1},\"exercises\":[\n" + exercises.joinToString(",\n") { Json.encodeToString(it) } + "\n]}\n")
    println("${exercises.size} positions written to $output")
}

private fun play(puzzle: Puzzle): List<Found> {
    val found = mutableListOf<Found>()
    var at = Position.of(puzzle.givens)
    val order = TechniqueCatalog.courses.map { it.id }
    while (true) {
        val patterns = order.associateWith { PatternFinder.find(it, at) }
        val noSingles = patterns.getValue("naked-single").isEmpty() && patterns.getValue("hidden-single").isEmpty()
        for ((technique, all) in patterns) if (technique.endsWith("single") || noSingles) all.mapNotNullTo(found) { question(puzzle, at, it) }
        at = at.after(patterns.values.firstOrNull { it.isNotEmpty() }?.first() ?: return found)
    }
}

/** Whether a smaller pattern of the same kind is part of this one. That one would be the better explanation. */
private fun hasSmaller(pattern: Pattern, at: Position): Boolean {
    fun parts(all: Int) = (2 until all).flatMap { size -> (0 until all).toList().combinations(size) }
    return when {
        pattern.technique.startsWith("naked-") -> parts(pattern.cells.size).any { part -> part.flatMap { at.candidates[pattern.cells[it]] }.toSet().size == part.size }
        pattern.technique.startsWith("hidden-") -> parts(pattern.digits.size).any { part -> part.flatMap { at.places(pattern.houses.single(), pattern.digits[it]) }.toSet().size == part.size }
        pattern.technique == "swordfish" -> parts(3).any { part ->
            part.flatMap { at.places(pattern.houses[it], pattern.digits.single()) }.map { cell -> pattern.covers.indexOfFirst { cell in it.cells } }.toSet().size == part.size
        }
        else -> false
    }
}

/** The pattern as a question, or null if it would be ambiguous, trivial or hard to read. */
private fun question(puzzle: Puzzle, at: Position, pattern: Pattern): Found? {
    val technique = pattern.technique
    val byDigit = TechniqueCatalog.byId(technique)!!.family in setOf(Family.WINGS, Family.FISH, Family.SINGLE_DIGIT)
    val house = when {
        byDigit -> null
        technique == "naked-single" -> House.of(pattern.cells.single()).last()
        else -> pattern.houses.single()
    }
    val scope = ExerciseScope(house?.let { HouseData(it.type, it.index) }, if (byDigit) pattern.digits.last() else null)
    val open = at.values.count { it == 0 }
    if (house != null && at.open(house).size < 4) return null
    // Pairs and triples in two houses at once remove candidates in both, which the question could not name
    if (technique.startsWith("naked-") && !technique.endsWith("single") && House.all.count { it.cells.containsAll(pattern.cells) } != 1) return null
    // Nor may one of the digits be locked in another house as well, where it could be removed too
    if (technique.startsWith("naked-") && !technique.endsWith("single") && pattern.digits.any { digit ->
            val holders = pattern.cells.filter { at.has(it, digit) }
            House.all.any { it != house && it.cells.containsAll(holders) && at.places(it, digit).size > holders.size }
        }) return null
    if (technique == "hidden-single" && (at.candidates[pattern.cells.single()].size < 3 || at.open(house!!).any { at.candidates[it].size == 1 })) return null
    if (pattern.eliminations.size > if (technique.endsWith("triple") || technique.endsWith("quadruple")) 6 else 4) return null
    if (hasSmaller(pattern, at)) return null
    // Three cells in one house are a naked triple, not what the lesson says about wings
    if (technique in setOf("xy-wing", "xyz-wing") && House.all.any { it.cells.containsAll(pattern.cells) }) return null
    val draft = Found(puzzle, at, pattern, scope, nearMisses(pattern, at), 0.0)
    if (patternsInScope(exercise(draft, "$technique/1", false)).map { it.effects }.distinct().size != 1) return null
    val marks = at.candidates.sumOf { it.size }
    return Found(puzzle, at, pattern, scope, draft.misses, marks / 10.0 + if (open < 25) 25.0 - open else 0.0)
}

/** One position for each of [numbers], all from different puzzles, as varied as possible and unlike the [published] ones. */
private fun choose(found: List<Found>, numbers: List<String>, published: List<Pattern>, used: MutableSet<String>): List<Found> {
    val chosen = published.toMutableList()
    return numbers.map { number ->
        val example = number == Exercise.EXAMPLE
        val next = found.filter { it.puzzle.id !in used && it.pattern.technique to it.puzzle.id !in REJECTED && (!example || it.misses.isNotEmpty()) }.minByOrNull { it ->
            val pattern = it.pattern
            fun repeated(key: (Pattern) -> Any?) = chosen.count { other -> key(other) == key(pattern) }
            it.cost + 4 * repeated { p -> p.houses.firstOrNull()?.type } + 4 * repeated { p -> p.digits } + 6 * repeated { p -> p.effects.size } + 3 * repeated { p -> p.houses } +
                // A lesson shows the usual case: more than one removal if there can be, not every cell with every digit
                (if (example && pattern.placements.isEmpty() && pattern.technique != "two-string-kite" && pattern.effects.size !in 2..3) 20 else 0) +
                (if (example && pattern.cells.any { cell -> pattern.technique.startsWith("naked-") && it.at.candidates[cell].size == pattern.digits.size && pattern.digits.size > 2 }) 40 else 0) +
                (if (example && pattern.technique == "swordfish" && pattern.cells.size == 9) 40 else 0)
        } ?: error("Not enough positions for ${found.firstOrNull()?.pattern?.technique}, number $number")
        used += next.puzzle.id
        chosen += next.pattern
        next
    }
}

private fun exercise(found: Found, id: String, example: Boolean): Exercise {
    val pattern = found.pattern
    fun data(houses: List<House>) = houses.map { HouseData(it.type, it.index) }
    // The lookalike nearest to the pattern is the easiest to compare with it
    val miss = found.misses.filter { it.cells.toSet() != pattern.cells.toSet() }.minByOrNull { miss ->
        miss.cells.sumOf { a -> pattern.cells.minOf { b -> kotlin.math.abs(a / 9 - b / 9) + kotlin.math.abs(a % 9 - b % 9) } } + miss.cells.size
    }
    return Exercise(
        id, pattern.technique, ExerciseSource(found.puzzle.id, found.puzzle.author), found.puzzle.givens,
        found.at.values.joinToString(""), found.at.candidates.map { Exercise.maskOf(it) }, found.puzzle.solution, found.scope,
        ExerciseRoles(pattern.cells, pattern.digits, data(pattern.houses), data(pattern.covers)), pattern.placements.isNotEmpty(),
        listOf(pattern.effects.sortedWith(compareBy({ it.cell }, { it.digit })).map { MarkData(it.cell, it.digit) }),
        if (example) miss else null, patternKey(pattern.technique)!!
    )
}
