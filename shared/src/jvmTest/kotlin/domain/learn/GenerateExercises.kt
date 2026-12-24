package domain.learn

import domain.SolutionFinder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.util.stream.Collectors

/** Practice positions for each technique, besides the worked example. */
private const val PRACTICE = 4

private class Puzzle(val id: String, val givens: String, val solution: String, val author: String)

/** A pattern on a board that would make a good question. Lower [cost] is better. */
private class Found(val puzzle: Puzzle, val at: Position, val pattern: Pattern, val scope: ExerciseScope, val misses: List<NearMiss>, val cost: Double)

/**
 * Finds the practice positions of the Learn screen in the bundled puzzles.
 *
 * Every puzzle is played from its givens, one pattern at a time and the simplest first, as a player with complete
 * pencil marks would. On the way, patterns are collected that are the only one of their kind in a named house, or for
 * a named digit. The puzzles themselves are only read.
 */
fun main(args: Array<String>) {
    val resources = File(args[0])
    val output = File(args.getOrNull(1) ?: "$resources/learn/exercises.json")
    val puzzles = listOf("beginner", "easy", "medium", "tough", "hard", "expert").flatMap { category ->
        Json.parseToJsonElement(File(resources, "puzzles/$category.json").readText()).jsonObject.getValue("puzzles").jsonArray.map { it.jsonObject }.map {
            fun text(key: String) = it.getValue(key).jsonPrimitive.content
            Puzzle("${category}_${text("puzzleId")}", text("givens").replace('.', '0'), text("solution"), text("author"))
        }
    }
    val found = puzzles.parallelStream().map(::play).collect(Collectors.toList()).flatten().groupBy { it.pattern.technique }
    val used = mutableSetOf<String>()
    // The rarest patterns choose their puzzles first
    val chosen = TechniqueCatalog.courses.map { it.id }.sortedBy { found[it].orEmpty().size }.associateWith { choose(found[it].orEmpty(), used) }
    val exercises = TechniqueCatalog.courses.flatMap { course ->
        chosen.getValue(course.id).mapIndexed { index, it -> exercise(it, "${course.id}/${if (index == 0) Exercise.EXAMPLE else index.toString()}", index == 0) }
    }
    for (exercise in exercises) {
        check(problemsOf(exercise).isEmpty()) { "${exercise.id}: ${problemsOf(exercise)}" }
        check(SolutionFinder.uniqueSolution(exercise.givens) == exercise.solution) { exercise.id }
        println("${exercise.id} ${exercise.source.puzzleId} ${exercise.scope} ${exercise.roles.cells} ${exercise.roles.digits} ${exercise.accepted.first().size} open=${exercise.values.count { it == '0' }}")
    }
    output.parentFile.mkdirs()
    // One line for each position keeps later changes readable
    output.writeText("{\"version\":1,\"exercises\":[\n" + exercises.joinToString(",\n") { Json.encodeToString(it) } + "\n]}\n")
    println("${exercises.size} positions written to $output; candidates found: ${found.mapValues { it.value.size }}")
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

/** The pattern as a question, or null if it would be ambiguous, trivial or hard to read. */
private fun question(puzzle: Puzzle, at: Position, pattern: Pattern): Found? {
    val technique = pattern.technique
    val byDigit = technique.endsWith("wing")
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
    if (pattern.eliminations.size > 4) return null
    // Three cells in one house are a naked triple, not what the lesson says about wings
    if (technique in setOf("xy-wing", "xyz-wing") && House.all.any { it.cells.containsAll(pattern.cells) }) return null
    val draft = Found(puzzle, at, pattern, scope, nearMisses(pattern, at), 0.0)
    if (patternsInScope(exercise(draft, "$technique/1", false)).map { it.effects }.distinct().size != 1) return null
    val marks = at.candidates.sumOf { it.size }
    return Found(puzzle, at, pattern, scope, draft.misses, marks / 10.0 + if (open < 25) 25.0 - open else 0.0)
}

/** The example first, then practice, all from different puzzles and as varied as possible. */
private fun choose(found: List<Found>, used: MutableSet<String>): List<Found> {
    val chosen = mutableListOf<Found>()
    repeat(PRACTICE + 1) { index ->
        val next = found.filter { it.puzzle.id !in used && (index > 0 || it.misses.isNotEmpty()) }.minBy { it ->
            fun repeated(key: (Found) -> Any?) = chosen.count { other -> key(other) == key(it) }
            val effects = it.pattern.effects.size
            it.cost + 4 * repeated { it.scope.house?.type } + 4 * repeated { it.pattern.digits } + 6 * repeated { it.pattern.effects.size } + 3 * repeated { it.pattern.houses.map { it.type } } +
                // A lesson shows the usual case: more than one removal, and for a triple all three digits in play
                if (index == 0 && it.pattern.placements.isEmpty() && effects !in 2..3) 20 else 0
        }
        used += next.puzzle.id
        chosen += next
    }
    return chosen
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
