package domain

import kotlinx.serialization.Serializable

/** Where a result belongs. Statistics and personal bests never mix them. */
enum class ResultSource { DAILY, LIBRARY, CUSTOM }

/**
 * One completed attempt. Written once, when the board is solved, and never changed afterwards.
 *
 * Every field has a default so that a later version can add fields, and read what this one wrote.
 */
@Serializable
data class GameResult(
    /** The save's ID and the number of the attempt: solving the same attempt again gives the same ID. */
    val id: String = "",
    val source: ResultSource = ResultSource.LIBRARY,
    /** The bundled or custom puzzle. For a daily challenge, the library puzzle whose board it uses. */
    val boardId: String = "",
    val category: DifficultyCategory = DifficultyCategory.CUSTOM,
    /** Solve time, or null if it was not recorded from start to finish. */
    val timeMs: Long? = null,
    /** False if the time does not cover the whole puzzle, as for an import that was already under way. */
    val comparable: Boolean = false,
    val hintRequests: Int = 0,
    val mistakes: Int = 0,
    /** True only if every digit was checked. Otherwise no recorded mistakes does not mean none were made. */
    val mistakesChecked: Boolean = false,
    /** When it was solved, or null for games finished before results were recorded. Never guessed. */
    val completedAt: Long? = null,
    /** The player's local date at that moment. */
    val completedOn: String? = null,
    /** The date of the daily challenge, which stays the same if it is solved later. */
    val dailyDate: String? = null,
    /** Statistics were cleared this many times before. Results of an earlier generation no longer count. */
    val generation: Int = 0
)

fun sourceOf(saveId: String, category: DifficultyCategory): ResultSource = when {
    DailySchedule.dateOf(saveId) != null -> ResultSource.DAILY
    saveId.startsWith("custom_") || category == DifficultyCategory.CUSTOM -> ResultSource.CUSTOM
    else -> ResultSource.LIBRARY
}

fun resultId(saveId: String, attempt: Int): String = "$saveId#$attempt"

/**
 * The result of a finished [game]. [completedAt] and [today] are null for games finished before results were
 * recorded: their date is unknown, and the save's timestamp is a version number that cannot stand in for it.
 */
fun resultOf(game: SavedGameState, completedAt: Long?, today: CivilDate?, generation: Int): GameResult {
    val source = sourceOf(game.puzzleId, game.category)
    return GameResult(
        id = resultId(game.puzzleId, game.attempt),
        source = source,
        boardId = game.boardId.ifEmpty { game.puzzleId },
        category = game.category,
        timeMs = game.elapsedTimeMs.takeIf { it > 0 && !game.timeUntracked },
        // Earlier versions did not note whether an import was already partly solved, so those stay apart too
        comparable = game.elapsedTimeMs > 0 && !game.timeUntracked &&
            (if (source == ResultSource.CUSTOM) game.importedProgress == false else game.importedProgress != true),
        hintRequests = game.hintCount,
        mistakes = game.mistakeCount,
        mistakesChecked = game.mistakesChecked == true,
        completedAt = completedAt,
        completedOn = today?.toString(),
        dailyDate = DailySchedule.dateOf(game.puzzleId)?.toString(),
        generation = generation
    )
}

/** Whether the times of two results say something about each other. Puzzles nobody has graded match only themselves. */
private fun comparable(a: GameResult, b: GameResult): Boolean =
    a.comparable && b.comparable && a.timeMs != null && b.timeMs != null &&
        a.source == b.source && a.category == b.category &&
        (a.category != DifficultyCategory.CUSTOM || a.boardId == b.boardId)

/**
 * By how many milliseconds [result] beats the best comparable time in [earlier], or null if it does not: a first
 * time, a tie and a slower time are not personal bests.
 */
fun improvement(result: GameResult, earlier: List<GameResult>): Long? {
    val best = earlier.filter { it.id != result.id && comparable(it, result) }.minOfOrNull { it.timeMs!! } ?: return null
    return (best - result.timeMs!!).takeIf { it > 0 }
}

/** Totals over some results. Each average and best comes with the number of results behind it. */
data class ResultSummary(
    val puzzles: Int,          // Different boards solved
    val completions: Int,      // Finished attempts, replays included
    val hintRequests: Int,
    val mistakes: Int,
    val checked: Int,          // Completions in which every digit was checked for mistakes
    val timed: Int,            // Completions with a time that covers the whole puzzle
    val bestMs: Long?,
    val averageMs: Long?
)

fun summarize(results: List<GameResult>): ResultSummary {
    val times = results.filter { it.comparable }.mapNotNull { it.timeMs }
    return ResultSummary(
        puzzles = results.distinctBy { it.boardId }.size,
        completions = results.size,
        hintRequests = results.sumOf { it.hintRequests },
        mistakes = results.sumOf { it.mistakes },
        checked = results.count { it.mistakesChecked },
        timed = times.size,
        bestMs = times.minOrNull(),
        averageMs = if (times.isEmpty()) null else times.sum() / times.size
    )
}

/** One summary for each difficulty that has results, from easiest to hardest. */
fun summarizeByCategory(results: List<GameResult>): List<Pair<DifficultyCategory, ResultSummary>> =
    results.groupBy { it.category }.toList().sortedBy { it.first.ordinal }.map { (category, group) -> category to summarize(group) }

/** The latest results first. Those without a date cannot be placed and are left out. */
fun recentResults(results: List<GameResult>, limit: Int): List<GameResult> =
    results.filter { it.completedAt != null }
        .sortedWith(compareByDescending<GameResult> { it.completedAt }.thenBy { it.id }).take(limit)

data class Streak(val current: Int, val best: Int)

/** Days whose challenge was solved on that same local date. Finishing late, or again, adds nothing. */
fun streakDays(results: List<GameResult>): Set<Int> = results
    .filter { it.source == ResultSource.DAILY && it.dailyDate != null && it.dailyDate == it.completedOn }
    .mapNotNull { CivilDate.parse(it.dailyDate!!)?.epochDay }.toSet()

/** Consecutive days up to [today]. Until today is over, a run that ends yesterday is still current. */
fun streak(results: List<GameResult>, today: CivilDate): Streak {
    val days = streakDays(results)
    fun runEndingAt(day: Int): Int = generateSequence(day) { it - 1 }.takeWhile { it in days }.count()
    return Streak(
        current = if (today.epochDay in days) runEndingAt(today.epochDay) else runEndingAt(today.epochDay - 1),
        best = days.filter { it + 1 !in days }.maxOfOrNull(::runEndingAt) ?: 0
    )
}

/**
 * How much of a bundled category is solved: [catalogue] is all its puzzle IDs, whatever is filtered or hidden. A
 * puzzle counts if a library result or a finished library save says so; a daily challenge with the same board does not.
 */
fun solvedInCatalogue(catalogue: Collection<String>, results: List<GameResult>, finishedSaves: Set<String>): Int {
    val solved = results.filter { it.source == ResultSource.LIBRARY }.map { it.boardId }.toSet() + finishedSaves
    return catalogue.toSet().count { it in solved }
}
