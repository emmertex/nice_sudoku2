import domain.learn.*
import i18n.LanguageConfig

/** Cell names and digit lists are written left to right in every language, also in the middle of Arabic text. */
private fun isolated(text: String) = "\u2066$text\u2069"

internal fun cellRef(cell: Int): String = isolated("R${cell / 9 + 1}C${cell % 9 + 1}")
internal fun cellRefs(cells: Iterable<Int>): String = isolated(cells.joinToString(", ") { "R${it / 9 + 1}C${it % 9 + 1}" })
private fun digitRefs(digits: Iterable<Int>): String = isolated(joinDigits(digits))

internal fun houseName(house: House): String = localized("ui.house.${house.type.name.lowercase()}", "number" to house.index + 1)
/** House names are words of the language, so they are listed with its own comma. */
internal fun houseNames(houses: List<House>): String =
    houses.joinToString(if (LanguageConfig.currentLanguage in setOf("ar", "ur")) "، " else ", ", transform = ::houseName)

/** House names are written small, but texts can begin with them. */
private fun sentence(text: String): String = text.replaceFirstChar { it.uppercase() }

/** Fill the placeholders of [text], which comes from a lesson file. */
internal fun filled(text: String, values: List<Pair<String, Any>>): String =
    sentence(values.fold(text) { result, (name, value) -> result.replace("{{$name}}", "$value") })

/** Everything a text can say about [pattern]. All of it is read from the pattern, so text and board cannot differ. */
internal fun patternValues(pattern: Pattern, at: Position): List<Pair<String, Any>> = buildList {
    add("cells" to cellRefs(pattern.cells))
    add("digits" to digitRefs(pattern.digits))
    add("houses" to houseNames(pattern.houses))
    add("covers" to houseNames(pattern.covers))
    pattern.houses.firstOrNull()?.let { house ->
        add("house" to houseName(house))
        add("missing" to digitRefs((1..9).filter { digit -> house.cells.none { at.values[it] == digit } }))
    }
    pattern.covers.firstOrNull()?.let { add("cover" to houseName(it)) }
    if (isWing(pattern.technique)) {
        val (hinge, first, second) = pattern.cells
        val z = pattern.digits.last()
        add("hinge" to cellRef(hinge))
        add("pincer1" to cellRef(first))
        add("pincer2" to cellRef(second))
        add("x" to (at.candidates[first] - z).joinToString())
        add("y" to (at.candidates[second] - z).joinToString())
        add("z" to z)
    }
    pattern.links.forEachIndexed { index, link ->
        add("line${index + 1}" to houseName(link.house))
        add("joined${index + 1}" to cellRef(link.joined))
        add("free${index + 1}" to cellRef(link.free))
    }
}

internal fun missValues(miss: NearMiss): List<Pair<String, Any>> = listOf(
    "missCells" to cellRefs(miss.cells), "missDigits" to digitRefs(miss.digits),
    "missHouse" to miss.house?.let { houseName(it.house) }.orEmpty(), "extra" to cellRef(miss.cells.last())
)

internal fun isWing(technique: String) = technique == "xy-wing" || technique == "xyz-wing"

/**
 * What the pattern is, in one or two sentences, without the move that follows from it. For singles the pattern and the
 * move are nearly the same, so with [guarded] the digit stays unnamed.
 */
internal fun patternText(pattern: Pattern, at: Position, guarded: Boolean = false): String {
    val key = patternKey(pattern.technique) ?: return ""
    val guard = if (guarded && pattern.placements.isNotEmpty()) "Start" else ""
    return sentence(localized("ui.patterns.$key$guard", *patternValues(pattern, at).toTypedArray()))
}

/** The exact move: one sentence for each digit. */
internal fun moveText(placements: Collection<Mark>, removals: Collection<Mark>): String {
    fun sentences(key: String, marks: Collection<Mark>) = marks.groupBy({ it.digit }, { it.cell }).entries.sortedBy { it.key }
        .map { (digit, cells) -> localized("ui.move.$key", "digit" to digit, "cells" to cellRefs(cells.sorted())) }
    return (sentences("place", placements) + sentences("remove", removals)).joinToString(" ")
}

internal fun moveText(marks: Collection<Mark>, places: Boolean): String =
    if (places) moveText(marks, emptyList()) else moveText(emptyList(), marks)

/** The digits and cells of [marks] as a list: "5 in R1C2, R3C4; 7 in R1C2". */
internal fun markList(marks: Collection<Mark>): String = marks.groupBy({ it.digit }, { it.cell }).entries.sortedBy { it.key }
    .joinToString("; ") { (digit, cells) -> localized("ui.learn.legend.digitsIn", "digits" to digit, "cells" to cellRefs(cells.sorted())) }

internal fun techniqueName(id: String): String = localized("ui.guide.$id.name")
internal fun techniqueSummary(id: String): String = localized("ui.guide.$id.summary")

/** Which technique applies? It names the house or digit of the exercise, and nothing that gives the technique away. */
internal fun recogniseText(exercise: Exercise): String = exercise.scope.digit?.let { localized("ui.practice.whichDigit", "digit" to it) }
    ?: localized("ui.practice.whichHouse", "house" to houseName(exercise.scope.house!!.house))

/** What is said once the technique is known. */
internal fun identifiedText(session: PracticeSession): String =
    localized(if (session.told) "ui.practice.told" else "ui.practice.identified", "technique" to techniqueName(session.exercise.technique))

internal fun reasonText(reason: Reason): String = localized("ui.practice.reasons.${reason.name.lowercase()}")

/** How long an exercise waits after each success, as listed in Help. */
internal fun reviewDays(): String = isolated(REVIEW_INTERVALS.joinToString(", "))

/** The question of an exercise. It names the technique and a house or digit, and nothing more. */
internal fun askText(exercise: Exercise): String = askText(exercise.technique, exercise.scope.house?.house, exercise.scope.digit)
internal fun askText(technique: String, house: House?, digit: Int?): String =
    localized("ui.ask.$technique", "house" to house?.let(::houseName).orEmpty(), "digit" to (digit ?: ""))

internal fun verdictText(verdict: Verdict, session: PracticeSession): String {
    fun about(key: String, mark: Mark, vararg more: Pair<String, Any>) =
        localized("ui.feedback.$key", "digit" to mark.digit, "cell" to cellRef(mark.cell), *more)
    return when (verdict) {
        Verdict.Empty -> localized("ui.feedback.empty")
        Verdict.Correct -> localized(if (session.alone) "ui.feedback.alone" else "ui.feedback.correct") + " " + moveText(session.answer, session.exercise.places)
        is Verdict.Partial -> localized("ui.feedback.partial", "found" to verdict.found, "total" to verdict.total)
        is Verdict.OtherMove -> about("otherMove", verdict.mark, "other" to techniqueName(verdict.technique), "technique" to techniqueName(session.exercise.technique))
        is Verdict.PatternCell -> about("patternCell", verdict.mark)
        is Verdict.NotSeen -> about("notSeen", verdict.mark)
        is Verdict.Unproven -> about(if (session.exercise.places) "unprovenPlace" else "unprovenRemove", verdict.mark)
    }
}
